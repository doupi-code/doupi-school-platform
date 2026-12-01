package com.doupi.stock.service.impl;

import com.doupi.common.exception.ServiceException;
import com.doupi.stock.mapper.StockGoodsMapper;
import com.doupi.stock.mapper.StockInItemMapper;
import com.doupi.stock.mapper.StockInMapper;
import com.doupi.stock.service.IStockInService;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 入库单逻辑删除与作废回退库存集成单元测试类
 * <p>
 * 所属分层：单元测试（面向 {@code ServiceImpl} 业务逻辑层与持久层 SQL 集成验证，所属模块：{@code doupi-stock}）
 * <p>
 * 核心职责与整体功能定位：
 * <ul>
 *   <li>在无完整 Spring Boot 容器与外部 MySQL 依赖的环境下，结合 H2 内存数据库、生产级 MyBatis XML 映射文件与 Spring 声明式事务 AOP 代理，端到端验证 {@link StockInServiceImpl} 的入库单删除与作废核心链路。</li>
 *   <li>重点验证正常入库单批量/单条删除自动回退库存并软删主表、保留明细供审计、已作废单据删除不重复扣库、先作废再删除防重扣、批内重复 ID 与失败整批回滚、历史待核实单据（{@code status="0"}）禁删、历史已软删单据幂等性以及多线程并发删除仅扣减一次库存等关键行为。</li>
 * </ul>
 * <p>
 * 依赖的核心组件 / 工具 / 第三方库：
 * <ul>
 *   <li>JUnit 5（{@code @BeforeEach}、{@code @AfterEach}、{@code @Test}、{@code Assertions}）：驱动测试生命周期与结果/异常断言。</li>
 *   <li>Spring JDBC &amp; EmbeddedDatabase（{@link EmbeddedDatabaseBuilder}、{@link EmbeddedDatabaseType#H2}、{@link JdbcTemplate}）：构建独立隔离的 H2 内存库并执行测试数据初始化与状态核查。</li>
 *   <li>MyBatis-Spring（{@link SqlSessionFactoryBean}、{@link SqlSessionTemplate}、{@link PathMatchingResourcePatternResolver}）：加载生产环境 {@code classpath*:mapper/stock/Stock*Mapper.xml} 与 {@code com.doupi.stock.domain} 别名，实例化真实 Mapper 代理。</li>
 *   <li>Spring AOP &amp; Transaction（{@link ProxyFactory}、{@link TransactionInterceptor}、{@link DataSourceTransactionManager}、{@link AnnotationTransactionAttributeSource}）：为 {@link StockInServiceImpl} 织入 {@code @Transactional} 拦截器，使方法级事务回滚与 {@code FOR UPDATE} 行锁真正生效。</li>
 *   <li>业务被测对象与异常：{@link IStockInService}、{@link StockInServiceImpl}、{@link StockInMapper}、{@link StockInItemMapper}、{@link StockGoodsMapper}、{@link ServiceException}。</li>
 *   <li>JDK 并发工具：{@link ExecutorService}、{@link Executors}、{@link CountDownLatch}、{@link Future}、{@link TimeUnit}，用于构造多线程并发栅栏压测。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>作为仓储入库账实一致性回归测试，专门守护入库单删除/作废时“库存不重扣、不漏扣、不扣负、异常全回滚、并发可串行”的资金与实物安全底线。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：本类为 JUnit 5 测试类（索引 {@code referencedBy} 为空），由 Maven Surefire 插件或 IDE 测试运行器在构建/测试阶段触发执行。</li>
 *   <li>下游依赖关系：
 *     <ol>
 *       <li>{@link IStockInService}（{@link StockInServiceImpl} 代理实例）→ 调用 {@code deleteEduStockInByInIds}、{@code deleteEduStockInByInId}、{@code cancelEduStockIn}</li>
 *       <li>{@link StockInMapper}、{@link StockInItemMapper}、{@link StockGoodsMapper} → 绑定生产 XML {@code mapper/stock/Stock*Mapper.xml}</li>
 *       <li>H2 内存数据表：{@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_goods}、{@code edu_supplier}、{@code sys_user}</li>
 *       <li>异常契约：校验 {@link ServiceException} 抛出与事务回滚行为</li>
 *     </ol>
 *   </li>
 * </ul>
 */
class StockInDeletionTest
{
    /** 独立隔离的 H2 内存数据库实例（每个测试方法独立新建并在结束后销毁，避免用例间数据串扰） */
    private EmbeddedDatabase database;
    /** Spring JDBC 操作模板（用于初始化表结构、预置基线测试数据及在事务外直接核查数据库最终落盘状态） */
    private JdbcTemplate jdbc;
    /** 织入声明式事务代理的入库单服务实例（被测目标 {@link StockInServiceImpl} 的 AOP 代理对象） */
    private IStockInService service;

    /**
     * 测试前置初始化：搭建 H2 内存表结构、装配 MyBatis 生产 Mapper 与 Spring 事务代理并预置基础物品库存
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>通过 {@link EmbeddedDatabaseBuilder} 启用唯一命名创建一个全新 H2 内存库及 {@link JdbcTemplate}。</li>
     *   <li>创建与生产字段对齐的测试表：{@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_goods}、{@code edu_supplier}、{@code sys_user}。</li>
     *   <li>配置 {@link SqlSessionFactoryBean} 扫描 {@code com.doupi.stock.domain} 与生产 {@code Stock*Mapper.xml}，创建 {@link SqlSessionTemplate}。</li>
     *   <li>实例化 {@link StockInServiceImpl} 并通过反射注入 {@link StockInMapper}、{@link StockInItemMapper}、{@link StockGoodsMapper}。</li>
     *   <li>通过 {@link ProxyFactory} 挂载基于 {@link DataSourceTransactionManager} 与 {@link AnnotationTransactionAttributeSource} 的 {@link TransactionInterceptor}，生成真实生效 {@code @Transactional} 的 {@link IStockInService} 代理。</li>
     *   <li>向 {@code edu_goods} 插入基线物品（{@code goods_id=10}，名称“试卷纸”，初始库存 {@code 100}，散张余量 {@code 23}）。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：本初始化方法本身无 {@code @Transactional}，但为被测 {@link IStockInService} 构建了事务代理环境。</li>
     *   <li>权限校验：不涉及（测试绕过 Web Controller 与 Spring Security）。</li>
     *   <li>参数校验：无入参。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>当 XML 路径解析失败、H2 建表异常或反射字段名不匹配时，直接抛出 {@link Exception} 使测试前置失败。</li>
     *   <li>未注入 {@code stockSeqService}（因本测试仅覆盖作废与删除路径，不触发新增入库单号生成）。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：JUnit 5 测试引擎在每个 {@code @Test} 方法执行前自动回调。</li>
     *   <li>内部依赖：{@link #inject(Object, String, Object)}、{@link EmbeddedDatabaseBuilder}、{@link SqlSessionFactoryBean}、{@link ProxyFactory}。</li>
     *   <li>下游交互：在 H2 内存库创建 {@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_goods}、{@code edu_supplier}、{@code sys_user} 表并写入基线物品数据；加载 {@code Stock*Mapper.xml}。</li>
     *   <li>返回流向：无返回值；初始化完成后的 {@code database}、{@code jdbc} 与带事务代理的 {@code service} 供后续各测试方法直接使用。</li>
     * </ul>
     *
     * @throws Exception 当 MyBatis 初始化、资源解析或反射注入 Mapper 失败时抛出
     */
    @BeforeEach
    void setUp() throws Exception
    {
        // 为每个用例生成唯一库名，彻底隔离 H2 内存库状态，防止并发或连续执行测试时相互污染
        database = new EmbeddedDatabaseBuilder().generateUniqueName(true)
                .setType(EmbeddedDatabaseType.H2).build();
        jdbc = new JdbcTemplate(database);
        // 仅构建入库删除/作废及联表查询涉及到的最小化表结构，保持列名与生产库完全一致
        jdbc.execute("""
                create table edu_stock_in (
                    in_id bigint primary key, in_no varchar(64), in_type varchar(1), supplier_id bigint,
                    in_time timestamp, operator varchar(64), operator_id bigint, remark varchar(500),
                    status varchar(1), del_flag varchar(1), declared_package_count int,
                    declared_amount decimal(12,2), create_by varchar(64), create_time timestamp,
                    update_by varchar(64), update_time timestamp)
                """);
        jdbc.execute("""
                create table edu_stock_in_item (
                    item_id bigint primary key, in_id bigint, goods_id bigint, quantity bigint,
                    price decimal(12,2), amount decimal(12,2), create_by varchar(64), create_time timestamp,
                    update_by varchar(64), update_time timestamp)
                """);
        jdbc.execute("""
                create table edu_goods (
                    goods_id bigint primary key, goods_name varchar(64), category varchar(64), supplier_id bigint,
                    grade varchar(64), spec varchar(64), unit varchar(20), stock_num bigint,
                    conversion_rate int, base_unit varchar(20), remain_sheets int, warn_low bigint,
                    location varchar(64), create_by varchar(64), create_time timestamp,
                    update_by varchar(64), update_time timestamp, del_flag varchar(1))
                """);
        // StockInMapper.xml 的 selectStockInVo 会左连接供应商表与用户表，即使本测试不主动查询也需建表保证 SQL 语义完备
        jdbc.execute("create table edu_supplier (supplier_id bigint primary key, supplier_name varchar(64))");
        jdbc.execute("create table sys_user (user_id bigint primary key, nick_name varchar(64))");

        // 直接加载生产 XML 映射文件，确保测试的是真实 SQL 与字段映射而非手写 Mock
        SqlSessionFactoryBean factory = new SqlSessionFactoryBean();
        factory.setDataSource(database);
        factory.setTypeAliasesPackage("com.doupi.stock.domain");
        factory.setMapperLocations(new PathMatchingResourcePatternResolver()
                .getResources("classpath*:mapper/stock/Stock*Mapper.xml"));
        SqlSessionTemplate session = new SqlSessionTemplate(factory.getObject());
        StockInServiceImpl target = new StockInServiceImpl();
        // 删除与作废流程不涉及生成单号，因此只需注入主表、明细与物品三个核心 Mapper
        inject(target, "stockInMapper", session.getMapper(StockInMapper.class));
        inject(target, "stockInItemMapper", session.getMapper(StockInItemMapper.class));
        inject(target, "stockGoodsMapper", session.getMapper(StockGoodsMapper.class));
        // 手动织入 Spring TransactionInterceptor，使 @Transactional 事务回滚及 FOR UPDATE 行锁在无容器单测中真实生效
        ProxyFactory proxy = new ProxyFactory(target);
        TransactionInterceptor transactions = new TransactionInterceptor();
        transactions.setTransactionManager(new DataSourceTransactionManager(database));
        transactions.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        proxy.addAdvice(transactions);
        service = (IStockInService) proxy.getProxy();
        // 预置基线物品 10（试卷纸）：库存 100、散张余量 23，用于后续验证常规回退扣库且不误改散张余量
        jdbc.update("insert into edu_goods (goods_id, goods_name, stock_num, remain_sheets) values (10, '试卷纸', 100, 23)");
    }

    /**
     * 测试后置清理：关闭并销毁当前测试用例对应的 H2 内存数据库实例
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>判断 {@code database} 非空后调用 {@link EmbeddedDatabase#shutdown()} 释放内存库资源与连接池。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务 / 权限 / 参数校验：均不涉及，无入参。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>空值保护：若 {@link #setUp()} 在建库前失败导致 {@code database == null}，安全跳过关闭避免二次空指针异常。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：JUnit 5 测试引擎在每个 {@code @Test} 方法执行完毕（无论通过或异常）后自动回调。</li>
     *   <li>内部依赖：无其他内部方法调用。</li>
     *   <li>下游交互：调用 {@link EmbeddedDatabase#shutdown()} 销毁 H2 内存数据库。</li>
     *   <li>返回流向：无返回值，完成单测资源回收。</li>
     * </ul>
     */
    @AfterEach
    void tearDown()
    {
        if (database != null)
        {
            database.shutdown();
        }
    }

    /**
     * 测试场景：批量删除“正常（未作废）”入库单时，自动回退该单全部明细对应物品库存并保留明细供追溯
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>预置入库单 {@code in_id=1}（{@code status="1"} 正常、{@code del_flag="0"} 未删除），包含明细 1（物品 10 数量 20）以及新增物品 11（“墨粉”，初始库存 40）和明细 2（物品 11 数量 5）。</li>
     *   <li>调用 {@link IStockInService#deleteEduStockInByInIds(Long[])} 删除 {@code [1L]}，断言主表返回影响行数 {@code 1}。</li>
     *   <li>核查落库结果：物品 10 库存从 100 回退至 80、物品 11 库存从 40 回退至 35、物品 10 散张余量 {@code remain_sheets} 仍为 23（不被误清零）、单据 {@code del_flag="2"}、{@code status="2"}，且明细表仍保留全部 2 条明细记录。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：测试方法无注解；被测 {@code service.deleteEduStockInByInIds} 通过 AOP 代理开启 {@code @Transactional(rollbackFor = Exception.class)}。</li>
     *   <li>权限 / 参数校验：不涉及，无入参。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>验证一单多明细（多物品）回退准确性，以及逻辑删除仅软删主表而不物理删明细的审计保留策略。</li>
     *   <li>若断言不满足，JUnit 抛出 {@code AssertionFailedError}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：JUnit 5 测试运行器。</li>
     *   <li>内部依赖：{@link #receipt(long, String, String, long, long)}、{@link #stock(long)}、{@link #flag(long)}、{@link #status(long)}。</li>
     *   <li>下游交互：{@code service.deleteEduStockInByInIds} → {@link StockInServiceImpl#deleteEduStockInByInIds} → {@code deleteEduStockInByInId} → {@code cancelEduStockIn} → {@link StockInMapper} / {@link StockInItemMapper} / {@link StockGoodsMapper} → H2 表 {@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_goods}。</li>
     *   <li>返回流向：无返回值；通过 {@code assertEquals} 验证服务返回值与数据库最终态。</li>
     * </ul>
     */
    @Test
    void deletingActiveReceiptReversesAllItsItems()
    {
        // status="1"(正常未作废)、del_flag="0"(未删除)，包含物品 10 入库 20 与物品 11 入库 5 共两条明细
        receipt(1, "1", "0", 10, 20);
        jdbc.update("insert into edu_goods (goods_id, goods_name, stock_num) values (11, '墨粉', 40)");
        jdbc.update("insert into edu_stock_in_item (item_id, in_id, goods_id, quantity) values (2, 1, 11, 5)");

        assertEquals(1, service.deleteEduStockInByInIds(new Long[]{1L}));

        // 验证多明细库存全部按原入库数量扣减回退，且文印散张余量 remain_sheets 未被联动改动
        assertEquals(80, stock(10));
        assertEquals(35, stock(11));
        assertEquals(23, jdbc.queryForObject("select remain_sheets from edu_goods where goods_id = 10", Integer.class));
        // 删除正常单据会先将其 status 置为 "2"(已作废)，再将 del_flag 置为 "2"(已逻辑删除)
        assertEquals("2", flag(1));
        assertEquals("2", status(1));
        // 故意保留 edu_stock_in_item 明细行不物理删除，确保历史账目可审计追溯
        assertEquals(2, jdbc.queryForObject("select count(*) from edu_stock_in_item", Integer.class));
    }

    /**
     * 测试场景：直接调用单条删除接口删除正常入库单时，同样会先回退库存再逻辑删除主表
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>预置正常入库单 {@code in_id=1}（物品 10 数量 20）。</li>
     *   <li>直接调用 {@link IStockInService#deleteEduStockInByInId(Long)}（{@code 1L}），断言返回 {@code 1}。</li>
     *   <li>验证物品 10 库存从 100 扣减至 80，单据 {@code del_flag} 更新为 {@code "2"}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：由 {@code service.deleteEduStockInByInId} 上的 {@code @Transactional(rollbackFor = Exception.class)} 独立开启事务并释放行锁。</li>
     *   <li>权限 / 参数校验：不涉及，无入参。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>覆盖绕过批处理接口直接调用单条删除方法时的事务与库存回退一致性；断言失败抛出 {@code AssertionFailedError}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：JUnit 5 测试运行器。</li>
     *   <li>内部依赖：{@link #receipt(long, String, String, long, long)}、{@link #stock(long)}、{@link #flag(long)}。</li>
     *   <li>下游交互：{@code service.deleteEduStockInByInId(1L)} → {@link StockInServiceImpl#deleteEduStockInByInId} → {@code cancelEduStockIn} → H2 表 {@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_goods}。</li>
     *   <li>返回流向：无返回值；断言验证影响行数与最终库存/删除状态。</li>
     * </ul>
     */
    @Test
    void singleDeletionAlsoReversesStock()
    {
        receipt(1, "1", "0", 10, 20);
        assertEquals(1, service.deleteEduStockInByInId(1L));
        assertEquals(80, stock(10));
        assertEquals("2", flag(1));
    }

    /**
     * 测试场景：删除“已作废（{@code status="2"}）”入库单时，仅逻辑删除主表而不再重复扣减库存
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>预置一张已处于作废状态的入库单 {@code in_id=1}（{@code status="2"}、{@code del_flag="0"}、明细数量 20）。</li>
     *   <li>调用 {@link IStockInService#deleteEduStockInByInIds(Long[])} 删除 {@code [1L]}，断言返回影响行数 {@code 1}。</li>
     *   <li>核查物品 10 库存仍维持 {@code 100}（未重复扣减），单据 {@code del_flag} 已变为 {@code "2"}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：受 {@code StockInServiceImpl#deleteEduStockInByInIds} 事务代理保护。</li>
     *   <li>权限 / 参数校验：不涉及，无入参。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>边界验证：当单据 {@code status} 已为 {@code "2"} 时跳过 {@code cancelEduStockIn}，防止作废时已回退的库存被删除动作再次扣除。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：JUnit 5 测试运行器。</li>
     *   <li>内部依赖：{@link #receipt(long, String, String, long, long)}、{@link #stock(long)}、{@link #flag(long)}。</li>
     *   <li>下游交互：{@code service.deleteEduStockInByInIds} → {@link StockInServiceImpl#deleteEduStockInByInId}（加行锁读取 {@code status="2"} 后跳过作废）→ {@link StockInMapper#deleteEduStockInByInId} → H2 表 {@code edu_stock_in}。</li>
     *   <li>返回流向：无返回值；通过断言确认库存保持不变且主表软删成功。</li>
     * </ul>
     */
    @Test
    void deletingCancelledReceiptDoesNotDeductAgain()
    {
        // status="2" 表示单据历史上已作废（库存当时已回退过），删除时不得再次扣减库存
        receipt(1, "2", "0", 10, 20);
        assertEquals(1, service.deleteEduStockInByInIds(new Long[]{1L}));
        assertEquals(100, stock(10));
        assertEquals("2", flag(1));
    }

    /**
     * 测试场景：同一张正常入库单“先作废、再删除”时，库存累计仅扣减一次
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>预置正常入库单 {@code in_id=1}（{@code status="1"}、{@code del_flag="0"}、物品 10 数量 20）。</li>
     *   <li>先调用 {@link IStockInService#cancelEduStockIn(Long)} 作废该单，断言返回 {@code 1}。</li>
     *   <li>再调用 {@link IStockInService#deleteEduStockInByInId(Long)} 删除该单，断言返回 {@code 1}。</li>
     *   <li>验证物品 10 库存从 100 仅扣减一次至 80。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：两次服务调用分别在各自独立的 {@code @Transactional} 事务中提交，真实模拟前台先点作废再点删除的两步操作。</li>
     *   <li>权限 / 参数校验：不涉及，无入参。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>覆盖作废与删除串联的状态机闭环；若第二次删除误触发作废，{@code cancelEduStockIn} 也会报错或重复扣库导致断言失败。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：JUnit 5 测试运行器。</li>
     *   <li>内部依赖：{@link #receipt(long, String, String, long, long)}、{@link #stock(long)}。</li>
     *   <li>下游交互：依次调用 {@code service.cancelEduStockIn(1L)} 与 {@code service.deleteEduStockInByInId(1L)} → H2 表 {@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_goods}。</li>
     *   <li>返回流向：无返回值；断言验证两步操作后总扣减量准确为 20。</li>
     * </ul>
     */
    @Test
    void cancelThenDeleteOnlyDeductsOnce()
    {
        receipt(1, "1", "0", 10, 20);
        assertEquals(1, service.cancelEduStockIn(1L));
        assertEquals(1, service.deleteEduStockInByInId(1L));
        assertEquals(80, stock(10));
    }

    /**
     * 测试场景：批量入参包含重复 ID（{@code [1L, 1L]}）及随后重复调用删除接口时，均保持幂等且仅扣库一次
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>预置正常入库单 {@code in_id=1}（物品 10 数量 20）。</li>
     *   <li>调用 {@link IStockInService#deleteEduStockInByInIds(Long[])} 传入重复主键 {@code [1L, 1L]}，断言仅实际删除 {@code 1} 行。</li>
     *   <li>再次调用 {@link IStockInService#deleteEduStockInByInId(Long)}（{@code 1L}），断言因已逻辑删除而返回 {@code 0}。</li>
     *   <li>验证物品 10 最终库存为 80（仅扣减一次）。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：批删中两次循环共享外层 {@code @Transactional} 事务，第一轮置 {@code del_flag="2"} 后同一连接内第二轮 {@code FOR UPDATE} 查询（过滤 {@code del_flag='0'}）立即返回 {@code null}。</li>
     *   <li>权限 / 参数校验：不涉及，无入参。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>幂等边界：验证批内重复 ID 去重与已软删单据再次删除时的零副作用幂等语义。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：JUnit 5 测试运行器。</li>
     *   <li>内部依赖：{@link #receipt(long, String, String, long, long)}、{@link #stock(long)}。</li>
     *   <li>下游交互：{@code service.deleteEduStockInByInIds([1L, 1L])} 与 {@code service.deleteEduStockInByInId(1L)} → {@link StockInMapper#selectEduStockInByInIdForUpdate} → H2 表 {@code edu_stock_in}、{@code edu_goods}。</li>
     *   <li>返回流向：无返回值；通过返回值与库存断言验证幂等性。</li>
     * </ul>
     */
    @Test
    void duplicateIdsAndRepeatedDeletionOnlyDeductOnce()
    {
        receipt(1, "1", "0", 10, 20);
        // 同一批次内包含重复 ID [1L, 1L] 时，第二轮查询因 del_flag 已变为 '2' 而返回 null，跳过且不重复扣库
        assertEquals(1, service.deleteEduStockInByInIds(new Long[]{1L, 1L}));
        assertEquals(0, service.deleteEduStockInByInId(1L));
        assertEquals(80, stock(10));
    }

    /**
     * 测试场景：批量删除中后续单据因库存不足失败时，整批事务回滚（已处理的先前单据库存与删除状态全部恢复）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>预置两张正常入库单：单 1（物品 10 数量 20）与单 2（物品 10 数量 90）；物品 10 当前总库存 100。</li>
     *   <li>调用 {@link IStockInService#deleteEduStockInByInIds(Long[])} 删除 {@code [1L, 2L]}：处理单 1 后库存暂降为 80，处理单 2 时因 {@code 80 < 90} 抛出 {@link ServiceException}。</li>
     *   <li>使用 {@code assertThrows(ServiceException.class, ...)} 捕获并验证业务异常，同时核查数据库：物品 10 库存回滚为 {@code 100}，单 1 的 {@code del_flag} 保持 {@code "0"}、{@code status} 保持 {@code "1"}，单 2 的 {@code del_flag} 保持 {@code "0"}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：直接验证 {@link StockInServiceImpl#deleteEduStockInByInIds(Long[])} 上的 {@code @Transactional(rollbackFor = Exception.class)} 在代理层生效，异常触发全批回滚。</li>
     *   <li>权限 / 参数校验：不涉及，无入参。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常捕获：{@code assertThrows} 捕获并校验 {@link ServiceException}。</li>
     *   <li>并发/原子边界：确保批量操作不会留下“单 1 已删且扣库、单 2 未删”的半成品脏状态。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：JUnit 5 测试运行器。</li>
     *   <li>内部依赖：{@link #receipt(long, String, String, long, long)}、{@link #stock(long)}、{@link #flag(long)}、{@link #status(long)}。</li>
     *   <li>下游交互：{@code service.deleteEduStockInByInIds([1L, 2L])} → {@link StockInServiceImpl}（单 1 扣库软删，单 2 在 {@code cancelEduStockIn} 抛异常，{@link TransactionInterceptor} 回滚 H2 事务）。</li>
     *   <li>返回流向：无返回值；通过异常及回滚后库表原值断言验证事务原子性。</li>
     * </ul>
     */
    @Test
    void batchFailureRollsBackEarlierStockAndDeletion()
    {
        // 物品 10 初始库存 100：扣完单 1 的 20 后仅剩 80，不足以回退单 2 的 90，必然触发 ServiceException
        receipt(1, "1", "0", 10, 20);
        receipt(2, "1", "0", 10, 90);

        assertThrows(ServiceException.class, () -> service.deleteEduStockInByInIds(new Long[]{1L, 2L}));

        // 验证 @Transactional(rollbackFor = Exception.class) 将单 1 已扣减的 20 库存及状态/删除标记全部回滚
        assertEquals(100, stock(10));
        assertEquals("0", flag(1));
        assertEquals("1", status(1));
        assertEquals("0", flag(2));
    }

    /**
     * 测试场景：历史进货待核实单据（{@code status="0"}）禁止直接删除与回退库存
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>预置一张历史待核实状态入库单 {@code in_id=1}（{@code status="0"}、{@code del_flag="0"}、物品 10 数量 20）。</li>
     *   <li>调用 {@link IStockInService#deleteEduStockInByInId(Long)}（{@code 1L}），断言抛出 {@link ServiceException}。</li>
     *   <li>验证物品 10 库存仍为 {@code 100} 且单据 {@code del_flag} 仍为 {@code "0"}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：在 {@code @Transactional} 内于 {@code cancelEduStockIn} 阶段拦截并抛出异常回滚。</li>
     *   <li>权限 / 参数校验：不涉及，无入参。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常捕获：{@code assertThrows} 捕获预期的 {@link ServiceException}（提示历史进货待核实单据禁止直接作废）。</li>
     *   <li>业务规则边界：保护 {@code status="0"} 的历史迁移待核实单据不被常规删除接口误扣当前库存或误软删。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：JUnit 5 测试运行器。</li>
     *   <li>内部依赖：{@link #receipt(long, String, String, long, long)}、{@link #stock(long)}、{@link #flag(long)}。</li>
     *   <li>下游交互：{@code service.deleteEduStockInByInId(1L)} → {@link StockInServiceImpl#deleteEduStockInByInId} → {@code cancelEduStockIn} 校验 {@code "0".equals(status)} 后抛出 {@link ServiceException}。</li>
     *   <li>返回流向：无返回值；断言异常与库表无变更。</li>
     * </ul>
     */
    @Test
    void historicalUnverifiedReceiptCannotBeDeleted()
    {
        // status="0" 代表历史进货待核实单据，尚未建立可靠库存对应关系，禁止通过删除自动扣减库存
        receipt(1, "0", "0", 10, 20);
        assertThrows(ServiceException.class, () -> service.deleteEduStockInByInId(1L));
        assertEquals(100, stock(10));
        assertEquals("0", flag(1));
    }

    /**
     * 测试场景：历史上已被直接软删（{@code del_flag="2"} 且 {@code status="1"}）的遗留单据，不会在后续删除或作废时被静默扣减库存
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>预置一张历史遗留状态异常单据 {@code in_id=1}（{@code status="1"} 但 {@code del_flag="2"}，物品 10 数量 20）。</li>
     *   <li>调用 {@link IStockInService#deleteEduStockInByInId(Long)}（{@code 1L}），因 {@code selectEduStockInByInIdForUpdate} 过滤 {@code del_flag='0'}，返回 {@code 0}（不触发作废扣库）。</li>
     *   <li>调用 {@link IStockInService#cancelEduStockIn(Long)}（{@code 1L}），同样因查询不到未删除记录而抛出 {@link ServiceException}。</li>
     *   <li>验证物品 10 库存仍保持 {@code 100}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：分别在 {@code deleteEduStockInByInId} 与 {@code cancelEduStockIn} 的 {@code @Transactional} 事务内执行。</li>
     *   <li>权限 / 参数校验：不涉及，无入参。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常捕获：{@code assertThrows} 校验 {@code cancelEduStockIn} 对已软删单据抛出 {@link ServiceException}。</li>
     *   <li>遗留数据边界：防止修复前已被直接软删的历史脏单据被再次操作时意外扣减现行库存。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：JUnit 5 测试运行器。</li>
     *   <li>内部依赖：{@link #receipt(long, String, String, long, long)}、{@link #stock(long)}。</li>
     *   <li>下游交互：{@code service.deleteEduStockInByInId(1L)} 与 {@code service.cancelEduStockIn(1L)} → {@link StockInMapper#selectEduStockInByInIdForUpdate}（条件 {@code del_flag = '0'} 返回空）→ H2 表 {@code edu_stock_in}。</li>
     *   <li>返回流向：无返回值；断言删除返回 0、作废抛异常且库存零变动。</li>
     * </ul>
     */
    @Test
    void alreadyDeletedLegacyReceiptIsNotSilentlyReversed()
    {
        // 模拟修复前旧版逻辑直接软删但未置 status='2' 的遗留数据，因 del_flag='2' 已被行锁查询过滤，不会再被静默回退扣库
        receipt(1, "1", "2", 10, 20);
        assertEquals(0, service.deleteEduStockInByInId(1L));
        assertThrows(ServiceException.class, () -> service.cancelEduStockIn(1L));
        assertEquals(100, stock(10));
    }

    /**
     * 测试场景：删除不存在的单据 ID、传入 {@code null} 数组或空数组时，安全返回 {@code 0} 且对库存无任何影响
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@code service.deleteEduStockInByInId(99L)}（不存在主键），断言返回 {@code 0}。</li>
     *   <li>调用 {@code service.deleteEduStockInByInIds(null)} 与 {@code new Long[0]}，均断言返回 {@code 0}。</li>
     *   <li>确认物品 10 库存仍为 {@code 100}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：各自在被测方法 {@code @Transactional} 代理内安全完成。</li>
     *   <li>权限 / 参数校验：无注解校验，验证服务层对 {@code null} / 空数组 / 不存在主键的防御性编程。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>空值与异常入参边界：确保不抛出 {@link NullPointerException} 或 {@link ServiceException}，返回 {@code 0}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：JUnit 5 测试运行器。</li>
     *   <li>内部依赖：{@link #stock(long)}。</li>
     *   <li>下游交互：{@code service.deleteEduStockInByInId(99L)}、{@code service.deleteEduStockInByInIds(null / [])} → {@link StockInServiceImpl} → H2 表 {@code edu_stock_in}。</li>
     *   <li>返回流向：无返回值；断言验证 0 影响行数及库存保持 100。</li>
     * </ul>
     */
    @Test
    void missingReceiptsAndEmptyBatchesHaveNoEffect()
    {
        assertEquals(0, service.deleteEduStockInByInId(99L));
        assertEquals(0, service.deleteEduStockInByInIds(null));
        assertEquals(0, service.deleteEduStockInByInIds(new Long[0]));
        assertEquals(100, stock(10));
    }

    /**
     * 测试场景：4 个线程同时并发删除同一张正常入库单时，依赖数据库行锁保证仅有 1 个线程删除成功且库存精确扣减一次
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>预置正常入库单 {@code in_id=1}（物品 10 数量 10）。</li>
     *   <li>创建 4 线程固定线程池与计数为 1 的 {@link CountDownLatch} 起跑栅栏，让 4 个工作线程就绪后在 {@code start.await(5, SECONDS)} 同步等待。</li>
     *   <li>调用 {@code start.countDown()} 同时放行 4 个线程并发执行 {@code service.deleteEduStockInByInId(1L)}。</li>
     *   <li>汇总 4 个 {@link Future} 返回的删除行数，断言总成功数为 {@code 1}（其余 3 个线程在 {@code FOR UPDATE} 锁释放后读得 {@code null} 并返回 {@code 0}），且物品 10 库存从 100 精确降至 90。</li>
     *   <li>在 {@code finally} 块中强制关闭线程池并校验 10 秒内完全终止，避免测试线程泄漏。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：4 个线程各自通过 {@code service} 代理开启独立数据库事务，利用 {@code selectEduStockInByInIdForUpdate}（{@code FOR UPDATE}）实现数据库级串行互斥。</li>
     *   <li>权限 / 参数校验：不涉及，无入参。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>并发超时保护：{@code start.await} 限定 5 秒、{@code result.get} 与 {@code workers.awaitTermination} 限定 10 秒，防止行锁死锁导致单测无限挂起。</li>
     *   <li>异常透传：若线程阻塞超时、被中断或并发执行抛异常，测试方法向上抛出 {@link Exception} 使测试失败。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：JUnit 5 测试运行器。</li>
     *   <li>内部依赖：{@link #receipt(long, String, String, long, long)}、{@link #stock(long)}、{@link ExecutorService}、{@link CountDownLatch}。</li>
     *   <li>下游交互：4 并发线程同时调用 {@code service.deleteEduStockInByInId(1L)} → {@link StockInServiceImpl#deleteEduStockInByInId} → {@link StockInMapper#selectEduStockInByInIdForUpdate}（H2 行锁排队）→ H2 表 {@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_goods}。</li>
     *   <li>返回流向：无返回值；通过总删除行数与最终库存断言并发安全。</li>
     * </ul>
     *
     * @throws Exception 当线程等待超时、被中断或子任务抛出执行异常时抛出
     */
    @Test
    void concurrentDeletesDeductExactlyOnce() throws Exception
    {
        receipt(1, "1", "0", 10, 10);
        // 使用 4 线程 + CountDownLatch 栅栏模拟高并发同时点击同一单据的删除请求
        ExecutorService workers = Executors.newFixedThreadPool(4);
        CountDownLatch start = new CountDownLatch(1);
        try
        {
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < 4; i++)
            {
                results.add(workers.submit(() -> {
                    // 栅栏等待 5 秒兜底，防止线程调度异常导致死等
                    assertTrue(start.await(5, TimeUnit.SECONDS));
                    return service.deleteEduStockInByInId(1L);
                }));
            }
            // 统一放行所有工作线程，最大化制造行锁竞争窗口
            start.countDown();
            int deleted = 0;
            for (Future<Integer> result : results)
            {
                deleted += result.get(10, TimeUnit.SECONDS);
            }
            // 仅首个抢到 FOR UPDATE 锁的线程返回 1，其余线程锁释放后重读 del_flag!='0' 返回 0
            assertEquals(1, deleted);
            assertEquals(90, stock(10));
        }
        finally
        {
            workers.shutdownNow();
            assertTrue(workers.awaitTermination(10, TimeUnit.SECONDS));
        }
    }

    /**
     * 测试数据构造辅助方法：向 H2 内存库插入一条入库单主表记录及对应的一条明细记录
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>向 {@code edu_stock_in} 插入主表记录（{@code in_id = id}，指定 {@code status} 与 {@code del_flag}）。</li>
     *   <li>向 {@code edu_stock_in_item} 插入关联明细记录（复用 {@code item_id = id}、{@code in_id = id}、指定 {@code goods_id} 与 {@code quantity}）。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：通过 {@link JdbcTemplate#update} 自动提交落库，使后续被测业务事务可直接读取该基线单据。</li>
     *   <li>权限 / 参数校验：私有测试辅助方法，无注解。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>当主表或明细表主键 {@code id} 重复时由 H2 抛出 {@code DataAccessException}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类各 {@code @Test} 测试方法（{@code deletingActiveReceiptReversesAllItsItems} 等 9 个用例）。</li>
     *   <li>内部依赖：类成员 {@link #jdbc}。</li>
     *   <li>下游交互：直接写入 H2 内存表 {@code edu_stock_in} 与 {@code edu_stock_in_item}。</li>
     *   <li>返回流向：无返回值；供后续测试调用 {@code service} 时读取测试单据。</li>
     * </ul>
     *
     * @param id 入库单主键 {@code in_id}（同时复用为首条明细的 {@code item_id}）
     * @param status 入库单状态编码（{@code "0"}-历史待核实，{@code "1"}-正常，{@code "2"}-已作废）
     * @param delFlag 逻辑删除标记（{@code "0"}-未删除，{@code "2"}-已逻辑删除）
     * @param goodsId 入库物品档案主键 {@code goods_id}
     * @param quantity 入库数量
     */
    private void receipt(long id, String status, String delFlag, long goodsId, long quantity)
    {
        jdbc.update("insert into edu_stock_in (in_id, status, del_flag) values (?, ?, ?)", id, status, delFlag);
        // 首条明细复用单据 id 作为 item_id，简化单明细测试用例的主键管理
        jdbc.update("insert into edu_stock_in_item (item_id, in_id, goods_id, quantity) values (?, ?, ?, ?)",
                id, id, goodsId, quantity);
    }

    /**
     * 测试断言辅助方法：直接查询指定物品当前在数据库中的实时库存数量
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>通过 {@link JdbcTemplate#queryForObject} 查询 {@code edu_goods.stock_num}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：独立只读查询，绕过 Service/MyBatis 缓存直接校验真实落盘数据。</li>
     *   <li>权限 / 参数校验：私有辅助方法，无注解。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>若 {@code goodsId} 不存在或 {@code stock_num} 为 {@code NULL}，拆箱或 {@code queryForObject} 将抛出异常。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类全部 10 个 {@code @Test} 验证方法。</li>
     *   <li>内部依赖：类成员 {@link #jdbc}。</li>
     *   <li>下游交互：只读查询 H2 表 {@code edu_goods}。</li>
     *   <li>返回流向：返回当前 {@code stock_num} 数值给 {@code assertEquals} 断言。</li>
     * </ul>
     *
     * @param goodsId 物品档案主键 {@code goods_id}
     * @return 该物品当前的数据库库存数量（{@code stock_num}）
     */
    private long stock(long goodsId)
    {
        return jdbc.queryForObject("select stock_num from edu_goods where goods_id = ?", Long.class, goodsId);
    }

    /**
     * 测试断言辅助方法：查询指定入库单当前在数据库中的逻辑删除标记（{@code del_flag}）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>通过 {@link JdbcTemplate#queryForObject} 按 {@code in_id} 读取 {@code edu_stock_in.del_flag}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务 / 权限 / 参数校验：私有只读查询辅助方法，无注解。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>当目标 {@code id} 不存在时 {@code queryForObject} 抛出 {@code EmptyResultDataAccessException}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #deletingActiveReceiptReversesAllItsItems()}、{@link #singleDeletionAlsoReversesStock()}、{@link #deletingCancelledReceiptDoesNotDeductAgain()}、{@link #batchFailureRollsBackEarlierStockAndDeletion()}、{@link #historicalUnverifiedReceiptCannotBeDeleted()}。</li>
     *   <li>内部依赖：类成员 {@link #jdbc}。</li>
     *   <li>下游交互：只读查询 H2 表 {@code edu_stock_in}。</li>
     *   <li>返回流向：返回 {@code del_flag} 字符串（{@code "0"} 或 {@code "2"}）用于结果断言。</li>
     * </ul>
     *
     * @param id 入库单主键 {@code in_id}
     * @return 入库单当前逻辑删除标记（{@code "0"}-正常未删，{@code "2"}-已逻辑删除）
     */
    private String flag(long id)
    {
        return jdbc.queryForObject("select del_flag from edu_stock_in where in_id = ?", String.class, id);
    }

    /**
     * 测试断言辅助方法：查询指定入库单当前在数据库中的业务状态码（{@code status}）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>通过 {@link JdbcTemplate#queryForObject} 按 {@code in_id} 读取 {@code edu_stock_in.status}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务 / 权限 / 参数校验：私有只读查询辅助方法，无注解。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>当目标 {@code id} 不存在时 {@code queryForObject} 抛出 {@code EmptyResultDataAccessException}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #deletingActiveReceiptReversesAllItsItems()}、{@link #batchFailureRollsBackEarlierStockAndDeletion()}。</li>
     *   <li>内部依赖：类成员 {@link #jdbc}。</li>
     *   <li>下游交互：只读查询 H2 表 {@code edu_stock_in}。</li>
     *   <li>返回流向：返回 {@code status} 字符串（{@code "0"} / {@code "1"} / {@code "2"}）用于状态流转与回滚断言。</li>
     * </ul>
     *
     * @param id 入库单主键 {@code in_id}
     * @return 入库单当前状态码（{@code "0"}-待核实，{@code "1"}-正常，{@code "2"}-已作废）
     */
    private String status(long id)
    {
        return jdbc.queryForObject("select status from edu_stock_in where in_id = ?", String.class, id);
    }

    /**
     * 反射依赖注入辅助方法：在无 Spring 容器状态下向被测目标对象注入私有字段（Mapper 代理）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>从 {@code target.getClass()} 获取指定名称的声明字段 {@link Field}。</li>
     *   <li>调用 {@code field.setAccessible(true)} 突破私有访问限制并赋值 {@code value}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务 / 权限 / 参数校验：静态私有反射工具方法，无注解。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>若字段不存在或类型不兼容，抛出 {@link NoSuchFieldException}、{@link IllegalAccessException} 或 {@link IllegalArgumentException}。</li>
     *   <li>注意 {@code getDeclaredField} 仅查找当前类声明字段，不扫描父类字段（本测试目标字段均直接声明于 {@link StockInServiceImpl}）。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类 {@link #setUp()}。</li>
     *   <li>内部依赖：JDK 反射 API（{@link Class#getDeclaredField(String)}、{@link Field#set(Object, Object)}）。</li>
     *   <li>下游交互：无数据库交互，仅对内存中的 {@link StockInServiceImpl} 实例字段赋值。</li>
     *   <li>返回流向：无返回值；注入后的 {@code target} 随后交由 {@link ProxyFactory} 包装成带事务拦截的代理对象。</li>
     * </ul>
     *
     * @param target 待注入依赖的目标对象（如 {@link StockInServiceImpl} 实例，不可为 {@code null}）
     * @param name 目标私有成员变量名（需与类内声明字段名完全一致）
     * @param value 待注入的依赖对象实例（如 MyBatis Mapper 代理）
     * @throws Exception 当字段不存在或反射访问失败时抛出
     */
    private static void inject(Object target, String name, Object value) throws Exception
    {
        // StockInServiceImpl 采用 @Autowired 字段注入且无构造器/Setter，单测环境下通过反射直接装配 Mapper 代理
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
