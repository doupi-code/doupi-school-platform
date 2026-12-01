package com.doupi.web;

import java.util.Set;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.autoconfigure.MybatisPlusAutoConfiguration;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInterceptor;
import com.doupi.framework.config.MyBatisConfig;
import com.doupi.recruit.mapper.MiniIdentityMapper;
import com.doupi.system.domain.SysConfig;
import com.doupi.system.mapper.SysConfigMapper;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * MyBatis-Plus 兼容性与招生微信身份绑定 Mapper 集成单元测试
 *
 * <p><b>所属模块：</b>{@code doupi-admin}（测试源集 {@code src/test/java}，跨模块验证 {@code doupi-framework}、{@code doupi-system} 与 {@code doupi-recruit} 持久层配置）<br>
 * <b>所属分层：</b>{@code 单元测试}（基于 JUnit 5 + H2 内存数据库 MySQL 兼容模式的持久层集成测试）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 在不依赖外部 MySQL 实例的前提下，构造与生产一致的 {@link MyBatisConfig} 与 {@link MybatisPlusAutoConfiguration} 上下文，集中验证两类关键兼容性风险：
 * <ol>
 *   <li><b>新旧持久层共存与分页拦截器唯一性：</b>校验 legacy {@link SysConfigMapper} XML 查询、PageHelper 6.1.1 分页插件（且确认仅注册 1 个 {@link PageInterceptor}，防止重复拦截导致分页计数或 SQL 改写异常）与 MyBatis-Plus {@link BaseMapper} 单表 CRUD 可在同一 {@code SqlSessionFactory} 下协同工作；</li>
 *   <li><b>{@link MiniIdentityMapper} 复杂 SQL 与事务幂等闭环：</b>校验微信外部身份映射、Java {@code record} 构造器 {@code ResultMap} 映射、部门维度待审核队列过滤、行级悲观锁（{@code FOR UPDATE}）、命令幂等表状态流转及事务回滚一致性。</li>
 * </ol></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>MyBatis-Plus 3.5.17：{@link MybatisPlusAutoConfiguration}、{@link MybatisConfiguration}、{@link BaseMapper}、{@link TableName}、{@link TableId}；</li>
 *   <li>PageHelper 6.1.1：{@link PageHelper}、{@link PageInterceptor}；</li>
 *   <li>项目内部组件：{@link MyBatisConfig}（加载 {@code application.yml} 并组装 {@code SqlSessionFactory}）、{@link SysConfigMapper}、{@link SysConfig}、{@link MiniIdentityMapper}；</li>
 *   <li>Spring 测试与事务基础设施：{@link AnnotationConfigApplicationContext}、{@link YamlPropertySourceLoader}、{@link DriverManagerDataSource}、{@link DataSourceTransactionManager}、{@link TransactionTemplate}；</li>
 *   <li>JUnit 5（{@link Test}、{@code Assertions}）与 H2 内存数据库（{@code MODE=MySQL}）。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 适用于后端升级 Spring Boot / MyBatis-Plus / PageHelper 版本或修改 {@code MyBatisConfig}、{@code MiniIdentityMapper.xml} 后执行快速本地回归，确保旧版 RuoYi 风格 XML 分页与新版校园平台绑定/幂等 SQL 语义无退化。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>Maven Surefire / IDE JUnit 5 测试运行器自动发现并执行本测试类中的 {@code @Test} 方法；无任何生产代码直接引用本类。</li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>Spring 容器配置：{@link MyBatisConfig}、{@link MybatisPlusAutoConfiguration}、{@code classpath:application.yml}；</li>
 *       <li>业务 Mapper 与领域模型：{@link SysConfigMapper}（{@link SysConfig}）、{@link MiniIdentityMapper}，以及测试内部探针 {@link ProbeMapper}（{@link Probe}）；</li>
 *       <li>内存数据库表（H2 {@code MODE=MySQL} 临时建表）：{@code sys_config}、{@code mapper_probe}、{@code sys_user}、{@code sys_external_identity}、{@code auth_binding_request}、{@code channel_idempotency}。</li>
 *     </ul>
 *   </li>
 * </ul></p>
 */
class MyBatisPlusCompatibilityTest
{
    /**
     * 验证旧版 XML Mapper + PageHelper 分页插件与 MyBatis-Plus BaseMapper CRUD 的共存兼容性
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>初始化名为 {@code plus-check} 的 H2 MySQL 模式内存库，创建旧版配置表 {@code sys_config}（写入 2 条测试记录）与 MyBatis-Plus 探针表 {@code mapper_probe}；</li>
     *   <li>通过 {@link #mapperContext(DriverManagerDataSource)} 启动精简 Spring 容器，校验 {@code SqlSessionFactory} 使用的是 {@link MybatisConfiguration}，且拦截器链中恰好只存在 1 个 {@link PageInterceptor}；</li>
     *   <li>使用 {@link PageHelper#startPage(int, int)} 对旧版 {@link SysConfigMapper#selectConfigList(SysConfig)} 执行第 2 页、每页 1 条且按 {@code config_id} 排序的分页查询，断言返回 {@code "Second"} 且总数为 2；</li>
     *   <li>向运行期 {@link MybatisConfiguration} 动态注册 {@link ProbeMapper}，调用 MyBatis-Plus 内置 {@code insert} 与 {@code selectById} 验证单表 CRUD 正常生效。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及 Spring 事务注解（无 {@code @Transactional}），DDL 与 DML 按自动提交执行；</li>
     *   <li>权限：无权限校验注解（离线单元测试）；</li>
     *   <li>参数校验：无方法入参，不涉及参数校验注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>未捕获任何异常，直接声明 {@code throws Exception} 由 JUnit 5 报告失败；</li>
     *   <li>使用 {@code try-with-resources} 自动关闭 JDBC 连接、语句与 {@link AnnotationConfigApplicationContext}，防止容器或连接泄漏污染后续测试；</li>
     *   <li>H2 连接串配置 {@code DB_CLOSE_DELAY=-1} 保证建表语句连接关闭后内存库表结构与数据在容器运行期间不丢失。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：JUnit 5 测试引擎触发执行。</li>
     *   <li>内部依赖：调用私有方法 {@link #mapperContext(DriverManagerDataSource)} 构建上下文，动态注册测试内部接口 {@link ProbeMapper} 与实体 {@link Probe}。</li>
     *   <li>下游交互：单元测试 → {@link MyBatisConfig} / {@link MybatisPlusAutoConfiguration} → {@link SqlSessionTemplate} → {@link SysConfigMapper#selectConfigList}（{@code sys_config}）与 {@link ProbeMapper}（{@code mapper_probe}）。</li>
     *   <li>返回流向：方法返回值为 {@code void}；所有校验通过 JUnit {@code assertEquals} / {@code assertInstanceOf} 断言输出测试结果。</li>
     * </ul></p>
     *
     * @throws Exception 当 H2 建表、YAML 配置读取或 Spring 容器刷新失败时抛出
     */
    @Test
    void loadsLegacyXmlAndPageHelperAlongsidePlusCrud() throws Exception
    {
        // 启用 MySQL 兼容模式及 DB_CLOSE_DELAY=-1，确保建表连接关闭后内存库在测试上下文销毁前持续保留数据
        var dataSource = new DriverManagerDataSource("jdbc:h2:mem:plus-check;MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
        try (var connection = dataSource.getConnection(); var statement = connection.createStatement())
        {
            statement.execute("""
                    CREATE TABLE sys_config (config_id INT PRIMARY KEY, config_name VARCHAR(80),
                    config_key VARCHAR(80), config_value VARCHAR(80), config_type VARCHAR(1),
                    create_by VARCHAR(64), create_time TIMESTAMP, update_by VARCHAR(64),
                    update_time TIMESTAMP, remark VARCHAR(120))
                    """);
            statement.execute("INSERT INTO sys_config(config_id,config_name) VALUES (1,'First'),(2,'Second')");
            statement.execute("CREATE TABLE mapper_probe (id BIGINT PRIMARY KEY, name VARCHAR(40))");
        }
        try (var context = mapperContext(dataSource))
        {
            var factory = context.getBean(org.apache.ibatis.session.SqlSessionFactory.class);
            var config = assertInstanceOf(MybatisConfiguration.class, factory.getConfiguration());
            // 必须保证 PageInterceptor 仅注册一次，避免 MyBatisConfig 与自动配置重复注入导致分页统计或 LIMIT 改写出错
            assertEquals(1, config.getInterceptors().stream().filter(PageInterceptor.class::isInstance).count());
            var sql = context.getBean(SqlSessionTemplate.class);
            var legacy = sql.getMapper(SysConfigMapper.class);
            // 验证 PageHelper 6.1.1 在 MybatisConfiguration 下对传统 XML 查询的拦截分页、排序与总条数统计是否准确
            try (var page = PageHelper.startPage(2, 1).setOrderBy("config_id"))
            {
                assertEquals("Second", legacy.selectConfigList(new SysConfig()).get(0).getConfigName());
                assertEquals(2, page.getTotal());
                assertEquals(1, page.getResult().size());
            }

            // ProbeMapper 位于测试类内部且不在业务 Mapper 扫描包下，故在运行期手动挂载到 Configuration 验证 BaseMapper CRUD
            config.addMapper(ProbeMapper.class);
            var mapper = sql.getMapper(ProbeMapper.class);
            var probe = new Probe();
            probe.setId(7L);
            probe.setName("plus");
            assertEquals(1, mapper.insert(probe));
            assertEquals("plus", mapper.selectById(7L).getName());
        }
    }

    /**
     * 验证 MiniIdentityMapper 的身份映射、部门队列过滤、幂等命令落库与事务回滚语义
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>构建 H2 内存库 {@code mini-identity}，注册自定义别名函数 {@code UTC_TIMESTAMP} 模拟 MySQL {@code UTC_TIMESTAMP(3)}，并创建 {@code sys_user}、{@code sys_external_identity}、{@code auth_binding_request}（含虚拟生成列 {@code pending_identity_id} 唯一约束）及 {@code channel_idempotency} 四张表；</li>
     *   <li>预置教职工与外部身份/绑定申请测试夹具：包含 {@code WECHAT} 已核验、{@code WECHAT} 待审与 {@code WEB} 访客记录；</li>
     *   <li>验证 {@code findIdentity}、{@code selectIdentity}（仅筛选 {@code provider='WECHAT'}）、{@code selectPendingBinding} 及 {@code selectQueue} 的按部门集合过滤逻辑（{@code all=false} 时空部门返回 0 条，{@code all=true} 返回全部有效队列项）；</li>
     *   <li>验证 {@code updateIdentity} 将已核验身份撤销为 {@code REVOKED} 后自动从审核队列剔除，以及 {@code upsertIdentity} 对同一 {@code (appId, openId)} 重复写入的幂等性；</li>
     *   <li>使用 {@link TransactionTemplate} 验证“写入幂等命令 + 插入绑定申请 + 更新身份状态”在同一事务中回滚时（{@code setRollbackOnly()}）全部撤销，随后提交相同流程验证成功落库、重放命中结果、锁定在职教职工并最终审批通过绑定。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：方法体内部显式通过 {@link TransactionTemplate} + {@link DataSourceTransactionManager} 管理编程式事务（含强制回滚与正常提交两个阶段），无声明式 {@code @Transactional} 注解；</li>
     *   <li>权限：无权限校验注解；测试通过 {@code all} 与 {@code departments} 参数直接验证 {@code selectQueue} 的部门行级数据范围过滤 SQL；</li>
     *   <li>参数校验：无方法入参，不涉及参数校验注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>H2 默认不原生提供 MySQL 的 {@code UTC_TIMESTAMP(int)} 精度函数，因此通过 {@code CREATE ALIAS UTC_TIMESTAMP} 注入确定性桩时间（{@code 2026-11-07T00:00}）以保证 SQL 兼容执行；</li>
     *   <li>验证 {@code provider='WEB'}（ID=3）不会被误当成微信身份查出（{@code selectIdentity(3, false)} 为 {@code null}）；</li>
     *   <li>验证空部门集合 {@code Set.of()} 且 {@code all=false} 时不会触发 SQL {@code IN ()} 语法错误而是安全返回 0 条；</li>
     *   <li>验证事务回滚后幂等表 {@code channel_idempotency} 与待审表均无残留脏记录，避免后续相同 {@code Idempotency-Key} 误判为已执行。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：JUnit 5 测试引擎触发执行。</li>
     *   <li>内部依赖：调用 {@link #mapperContext(DriverManagerDataSource)} 初始化 MyBatis 上下文，并借助 Spring {@link TransactionTemplate} 驱动事务边界。</li>
     *   <li>下游交互：单元测试 → {@link MiniIdentityMapper}（{@code MiniIdentityMapper.xml}）→ H2 内存表 {@code sys_user}、{@code sys_external_identity}、{@code auth_binding_request}、{@code channel_idempotency}。</li>
     *   <li>返回流向：方法返回 {@code void}；所有数据映射、过滤与锁/事务状态均通过 {@code assertEquals} / {@code assertNull} 断言校验。</li>
     * </ul></p>
     *
     * @throws Exception 当 H2 函数/DDL 初始化或 Spring 上下文构建失败时抛出
     */
    @Test
    void mapsMiniIdentityAndFiltersBindingQueueByDepartment() throws Exception
    {
        var dataSource = new DriverManagerDataSource("jdbc:h2:mem:mini-identity;MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
        try (var connection = dataSource.getConnection(); var statement = connection.createStatement())
        {
            // H2 不内置带精度参数的 UTC_TIMESTAMP(3)，注册固定返回值的 Java 别名使 MiniIdentityMapper.xml 的 UTC 时间写入语句可直接执行
            statement.execute("""
                    CREATE ALIAS UTC_TIMESTAMP AS $$
                    java.time.LocalDateTime utcTimestamp(int precision) {
                        return java.time.LocalDateTime.of(2026, 11, 7, 0, 0);
                    }
                    $$
                    """);
            statement.execute("""
                    CREATE TABLE sys_user (user_id BIGINT PRIMARY KEY, dept_id BIGINT,
                    user_name VARCHAR(30), nick_name VARCHAR(30), status VARCHAR(1) DEFAULT '0',
                    del_flag VARCHAR(1) DEFAULT '0', auth_version BIGINT DEFAULT 0)
                    """);
            statement.execute("""
                    CREATE TABLE sys_external_identity (identity_id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    user_id BIGINT, provider VARCHAR(16), app_id VARCHAR(64),
                    subject_id VARCHAR(128), link_status VARCHAR(16), created_at TIMESTAMP,
                    verified_by BIGINT, verified_at TIMESTAMP, UNIQUE (provider, app_id, subject_id))
                    """);
            // 复刻 MySQL 生成列唯一索引：确保同一外部身份同一时刻最多只有一条 PENDING 状态的绑定申请
            statement.execute("""
                    CREATE TABLE auth_binding_request (binding_request_id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    identity_id BIGINT, staff_user_id BIGINT, status VARCHAR(16), reason VARCHAR(300),
                    version BIGINT DEFAULT 0, created_at TIMESTAMP, reviewed_by BIGINT,
                    review_remark VARCHAR(300), reviewed_at TIMESTAMP,
                    pending_identity_id BIGINT GENERATED ALWAYS AS (CASE WHEN status='PENDING' THEN identity_id END),
                    UNIQUE (pending_identity_id))
                    """);
            statement.execute("""
                    CREATE TABLE channel_idempotency (command_id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    scope_key VARCHAR(128), action_code VARCHAR(64), idempotency_key VARCHAR(64),
                    payload_hash CHAR(64), http_status SMALLINT, result_json VARCHAR(400), created_at TIMESTAMP,
                    UNIQUE (scope_key, action_code, idempotency_key))
                    """);
            statement.execute("""
                    INSERT INTO sys_user(user_id,dept_id,user_name,nick_name)
                    VALUES (42,5,'staff-a','Staff A'),(43,6,'staff-b','Staff B')
                    """);
            // 故意插入一条 provider='WEB' 且与第 1 条同 subject_id 的记录，验证 XML 中的 provider='WECHAT' 隔离条件不会串号
            statement.execute("""
                    INSERT INTO sys_external_identity(identity_id,user_id,provider,app_id,subject_id,link_status) VALUES
                    (1,42,'WECHAT','school','subject-a','VERIFIED'),
                    (2,NULL,'WECHAT','school','subject-b','PENDING'),
                    (3,NULL,'WEB','school','subject-a','VISITOR')
                    """);
            statement.execute("""
                    INSERT INTO auth_binding_request(binding_request_id,identity_id,staff_user_id,status,reason,version)
                    VALUES (101,1,42,'VERIFIED','approved test',1), (102,2,43,'PENDING','pending test',0)
                    """);
        }

        try (var context = mapperContext(dataSource))
        {
            var mapper = context.getBean(SqlSessionTemplate.class).getMapper(MiniIdentityMapper.class);
            assertEquals(new MiniIdentityMapper.Identity(1, 42L, "VERIFIED", 101L, "school", "subject-a", 0L),
                    mapper.findIdentity("school", "subject-a"));
            assertNull(mapper.findIdentity("other-school", "subject-a"));
            // ID=3 为 WEB 渠道记录，MiniIdentityMapper 仅查询 WECHAT 渠道，因此应返回 null
            assertNull(mapper.selectIdentity(3, false));
            assertEquals(102, mapper.selectPendingBinding(2).id());
            // 验证部门数据权限过滤：仅 dept_id=5 返回 1 条，空部门集合走 AND 1=0 返回 0 条，all=true 返回全部 2 条
            assertEquals(42, mapper.selectQueue(false, Set.of("5"), Long.MAX_VALUE).get(0).staffId());
            assertEquals(1, mapper.selectQueue(false, Set.of("5"), Long.MAX_VALUE).size());
            assertEquals(0, mapper.selectQueue(false, Set.of(), Long.MAX_VALUE).size());
            assertEquals(2, mapper.selectQueue(true, Set.of(), Long.MAX_VALUE).size());
            // 将身份 1 置为 REVOKED 并解绑 user_id 后，selectQueue 应自动排除该历史已撤销记录，仅剩身份 2 的待审申请
            mapper.updateIdentity(1, null, "REVOKED", null);
            assertEquals(new MiniIdentityMapper.Identity(1, null, "REVOKED", null, "school", "subject-a", null),
                    mapper.selectIdentity(1, false));
            assertEquals(1, mapper.selectQueue(true, Set.of(), Long.MAX_VALUE).size());
            // 连续两次 upsertIdentity 同一微信主体，验证 ON DUPLICATE KEY UPDATE 不产生重复行且首次创建的访客 ID 保持不变
            mapper.upsertIdentity("school", "subject-c");
            var visitor = mapper.findIdentity("school", "subject-c");
            mapper.upsertIdentity("school", "subject-c");
            assertEquals(visitor, mapper.findIdentity("school", "subject-c"));

            var transaction = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
            String scope = "IDENTITY:" + visitor.id();
            String hash = "a".repeat(64);
            // 阶段一：模拟申请绑定流程在事务末尾回滚，验证幂等命令记录、待审申请与身份状态均被完整回滚
            transaction.executeWithoutResult(status -> {
                mapper.upsertCommand(scope, "BINDING_APPLY", "same-key", hash);
                var command = mapper.lockCommand(scope, "BINDING_APPLY", "same-key");
                mapper.selectIdentity(visitor.id(), true);
                mapper.insertBinding(visitor.id(), 43, "fixture reason");
                mapper.updateIdentity(visitor.id(), null, "PENDING", null);
                mapper.finishCommand(command.id(), 201, "{}");
                status.setRollbackOnly();
            });
            assertNull(mapper.lockCommand(scope, "BINDING_APPLY", "same-key"));
            assertNull(mapper.selectPendingBinding(visitor.id()));
            assertEquals("VISITOR", mapper.selectIdentity(visitor.id(), false).status());

            // 阶段二：使用同一 Idempotency-Key 重新提交并正常提交事务，验证命令结果落库且再次 upsertCommand 不会覆盖已有 result_json
            transaction.executeWithoutResult(status -> {
                mapper.upsertCommand(scope, "BINDING_APPLY", "same-key", hash);
                var command = mapper.lockCommand(scope, "BINDING_APPLY", "same-key");
                mapper.selectIdentity(visitor.id(), true);
                mapper.insertBinding(visitor.id(), 43, "fixture reason");
                mapper.updateIdentity(visitor.id(), null, "PENDING", null);
                mapper.finishCommand(command.id(), 201, "{}");
            });
            mapper.upsertCommand(scope, "BINDING_APPLY", "same-key", hash);
            assertEquals("{}", mapper.lockCommand(scope, "BINDING_APPLY", "same-key").result());
            var pending = mapper.selectPendingBinding(visitor.id());
            // 阶段三：模拟管理员审核通过绑定，在单事务内加锁身份、申请单与在职教职工记录，并将双方状态更新为 VERIFIED
            transaction.executeWithoutResult(status -> {
                mapper.selectIdentity(visitor.id(), true);
                mapper.selectBinding(pending.id(), true);
                assertEquals(43L, mapper.lockActiveStaff(43));
                mapper.reviewBinding(pending.id(), 42, "VERIFIED", "fixture approval");
                mapper.updateIdentity(visitor.id(), 43L, "VERIFIED", 42L);
            });
            assertEquals(pending.id(), mapper.selectIdentity(visitor.id(), false).bindingId());
            assertEquals(pending.id(), mapper.lockCurrentBinding(visitor.id(), 43));
        }
    }

    /**
     * 构建仅包含 MyBatis / MyBatis-Plus 持久层 Bean 的轻量 Spring 测试应用上下文
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>创建独立的 {@link AnnotationConfigApplicationContext}（避免拉起全量 Web、Redis 与 Security 组件）；</li>
     *   <li>从类路径加载 {@code application.yml} 属性源以复用生产级的 {@code mybatis-plus.*} 与 {@code pagehelper.*} 配置；</li>
     *   <li>注册 {@link MyBatisConfig} 与 {@link MybatisPlusAutoConfiguration}，并注入外部传入的内存 {@link javax.sql.DataSource}；</li>
     *   <li>调用 {@code refresh()} 完成 {@code SqlSessionFactory}、{@code SqlSessionTemplate} 与各 XML Mapper 的解析装配。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无（测试类私有辅助装配方法，不涉及事务、权限或参数校验注解）。</p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>若 {@code application.yml} 缺失或 {@code dataSource} 为 {@code null}，将在加载属性或容器刷新阶段抛出异常；</li>
     *   <li>调用方负责通过 {@code try-with-resources} 关闭返回的上下文，释放底层 Bean 资源。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本测试类的 {@link #loadsLegacyXmlAndPageHelperAlongsidePlusCrud()} 与 {@link #mapsMiniIdentityAndFiltersBindingQueueByDepartment()}。</li>
     *   <li>内部依赖：{@link YamlPropertySourceLoader}、{@link MyBatisConfig}、{@link MybatisPlusAutoConfiguration}。</li>
     *   <li>下游交互：读取类路径 {@code application.yml} 并将传入的 H2 {@link DriverManagerDataSource} 绑定到 Spring 容器中的 {@code SqlSessionFactory}。</li>
     *   <li>返回流向：返回已刷新的 {@link AnnotationConfigApplicationContext}，供测试方法获取 {@code SqlSessionFactory} 与 {@code SqlSessionTemplate}。</li>
     * </ul></p>
     *
     * @param dataSource 已完成建表初始化的测试用 H2 {@link DriverManagerDataSource} 实例（不可为 {@code null}）
     * @return 已完成刷新的轻量 Spring 应用上下文实例
     * @throws Exception 当读取 {@code application.yml} 失败或 Spring 上下文刷新失败时抛出
     */
    private AnnotationConfigApplicationContext mapperContext(DriverManagerDataSource dataSource) throws Exception
    {
        var context = new AnnotationConfigApplicationContext();
        // 复用主工程 application.yml 中的 type-aliases-package、mapper-locations 与 pagehelper 参数，保证测试贴近真实启动配置
        new YamlPropertySourceLoader().load("mapper-test", new ClassPathResource("application.yml"))
                .forEach(context.getEnvironment().getPropertySources()::addLast);
        context.register(MyBatisConfig.class, MybatisPlusAutoConfiguration.class);
        context.registerBean(javax.sql.DataSource.class, () -> dataSource);
        context.refresh();
        return context;
    }

    /**
     * 用于验证 MyBatis-Plus {@link BaseMapper} 基础 CRUD 能力的内部测试探针 Mapper 接口
     *
     * <p><b>所属模块：</b>{@code doupi-admin}（测试内部辅助接口）<br>
     * <b>所属分层：</b>{@code Mapper}（MyBatis-Plus 持久层接口，仅限本测试类使用）</p>
     *
     * <p><b>核心职责与业务定位：</b>
     * 继承 {@link BaseMapper}{@code <Probe>} 而不编写任何 XML 映射文件，专用于验证 MyBatis-Plus 在 {@link MyBatisConfig} 托管下自动生成单表插入与主键查询语句的能力。</p>
     *
     * <p><b>【调用总览】</b>
     * <ul>
     *   <li><b>上游调用方：</b>{@link MyBatisPlusCompatibilityTest#loadsLegacyXmlAndPageHelperAlongsidePlusCrud()}。</li>
     *   <li><b>下游依赖：</b>{@link BaseMapper}、实体类 {@link Probe}、H2 内存表 {@code mapper_probe}。</li>
     * </ul></p>
     */
    interface ProbeMapper extends BaseMapper<Probe>
    {
    }

    /**
     * 用于测试 MyBatis-Plus 实体映射与主键策略的内部测试探针实体类
     *
     * <p><b>所属模块：</b>{@code doupi-admin}（测试内部实体）<br>
     * <b>所属分层：</b>{@code Entity/Domain}（对应 H2 测试表 {@code mapper_probe}）</p>
     *
     * <p><b>核心职责与业务定位：</b>
     * 配合 {@link ProbeMapper} 验证 {@link TableName} 与 {@link TableId}（{@link IdType#INPUT}）注解在测试环境中的表名与主键映射行为，避免污染任何生产业务表结构。</p>
     *
     * <p><b>【调用总览】</b>
     * <ul>
     *   <li><b>上游调用方：</b>{@link MyBatisPlusCompatibilityTest#loadsLegacyXmlAndPageHelperAlongsidePlusCrud()} 构造并传入 {@link ProbeMapper}。</li>
     *   <li><b>下游依赖：</b>映射 H2 测试表 {@code mapper_probe}（字段 {@code id}、{@code name}），无外部服务或字典枚举依赖。</li>
     * </ul></p>
     */
    @TableName("mapper_probe")
    public static class Probe
    {
        /**
         * 探针主键 ID（对应数据库表 {@code mapper_probe.id}；采用 {@link IdType#INPUT} 由测试代码显式赋值，无字典/枚举值）
         */
        @TableId(type = IdType.INPUT)
        private Long id;
        /**
         * 探针名称（对应数据库表 {@code mapper_probe.name}；用于验证普通字段读写映射，无字典/枚举值）
         */
        private String name;

        /**
         * 获取探针主键 ID
         *
         * <p><b>事务 / 权限 / 参数校验标注：</b>无（实体属性访问器）。</p>
         *
         * <p><b>【调用链路】</b>
         * <ul>
         *   <li>上游调用方：MyBatis-Plus 插入/序列化反射读取或测试断言读取。</li>
         *   <li>内部依赖：直接返回成员变量 {@link #id}。</li>
         *   <li>下游交互：无数据库或外部交互。</li>
         *   <li>返回流向：返回主键值供 {@link ProbeMapper} 构建 SQL 参数。</li>
         * </ul></p>
         *
         * @return 探针主键 ID（未赋值时可能为 {@code null}）
         */
        public Long getId()
        {
            return id;
        }

        /**
         * 设置探针主键 ID
         *
         * <p><b>事务 / 权限 / 参数校验标注：</b>无（实体属性修改器）。</p>
         *
         * <p><b>【调用链路】</b>
         * <ul>
         *   <li>上游调用方：{@link MyBatisPlusCompatibilityTest#loadsLegacyXmlAndPageHelperAlongsidePlusCrud()} 赋值及 MyBatis 结果集回填。</li>
         *   <li>内部依赖：写入成员变量 {@link #id}。</li>
         *   <li>下游交互：无数据库或外部交互。</li>
         *   <li>返回流向：无返回值（{@code void}），变更保存于当前 {@link Probe} 实例。</li>
         * </ul></p>
         *
         * @param id 待设置的探针主键 ID（测试场景显式传入 {@code 7L}）
         */
        public void setId(Long id)
        {
            this.id = id;
        }

        /**
         * 获取探针名称
         *
         * <p><b>事务 / 权限 / 参数校验标注：</b>无（实体属性访问器）。</p>
         *
         * <p><b>【调用链路】</b>
         * <ul>
         *   <li>上游调用方：{@link MyBatisPlusCompatibilityTest#loadsLegacyXmlAndPageHelperAlongsidePlusCrud()} 校验查询结果及 MyBatis 参数读取。</li>
         *   <li>内部依赖：直接返回成员变量 {@link #name}。</li>
         *   <li>下游交互：无数据库或外部交互。</li>
         *   <li>返回流向：返回名称字符串供 {@code assertEquals} 断言比对。</li>
         * </ul></p>
         *
         * @return 探针名称（未赋值时可能为 {@code null}）
         */
        public String getName()
        {
            return name;
        }

        /**
         * 设置探针名称
         *
         * <p><b>事务 / 权限 / 参数校验标注：</b>无（实体属性修改器）。</p>
         *
         * <p><b>【调用链路】</b>
         * <ul>
         *   <li>上游调用方：{@link MyBatisPlusCompatibilityTest#loadsLegacyXmlAndPageHelperAlongsidePlusCrud()} 初始化测试实体及 MyBatis 查询结果反序列化。</li>
         *   <li>内部依赖：写入成员变量 {@link #name}。</li>
         *   <li>下游交互：无数据库或外部交互。</li>
         *   <li>返回流向：无返回值（{@code void}），变更保存于当前 {@link Probe} 实例。</li>
         * </ul></p>
         *
         * @param name 待设置的探针名称（测试场景传入 {@code "plus"}）
         */
        public void setName(String name)
        {
            this.name = name;
        }
    }
}
