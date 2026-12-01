package com.doupi.edu.service.impl;

import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.doupi.common.exception.ServiceException;
import com.doupi.common.utils.DateUtils;
import com.doupi.common.utils.StringUtils;
import com.doupi.edu.domain.EduClass;
import com.doupi.edu.domain.EduPrintRecord;
import com.doupi.edu.domain.EduTeacher;
import com.doupi.edu.mapper.EduClassMapper;
import com.doupi.edu.mapper.EduPrintRecordMapper;
import com.doupi.edu.mapper.EduTeacherMapper;
import com.doupi.edu.service.IEduPrintRecordService;
import com.doupi.stock.domain.StockGoods;
import com.doupi.stock.domain.StockOut;
import com.doupi.stock.domain.StockOutItem;
import com.doupi.stock.mapper.StockGoodsMapper;
import com.doupi.stock.service.IStockOutService;
import com.doupi.system.service.ISysConfigService;

/**
 * 印刷登记 Service 业务层实现类（教务文印管理与耗材库存联动核心实现）
 * <p>
 * 所属分层：ServiceImpl（业务逻辑实现层，隶属于 {@code doupi-edu} 教务管理模块）
 * <p>
 * 所属模块：教务管理 - 文印登记与耗材联动子模块（{@code doupi-edu}）
 * <p>
 * 核心职责与整体功能定位：
 * <ul>
 *   <li>实现 {@link IEduPrintRecordService} 接口契约，统筹校园文印登记单（{@code edu_print_record}）的查询、单条/批量新增、编辑修改、单条/批量完工、单条/批量作废、印刷错误损耗补扣及逻辑删除全流程；</li>
 *   <li>承担“文印登记 ↔ 仓储耗材出库”双向强一致性事务编排：新增文印时自动生成耗材出库单扣减纸张，待印刷状态下修改耗纸参数时冲销旧出库单并重建新出库单，作废或删除时同步作废/删除关联出库单回退库存，发生印刷错误损耗时独立追加出库扣减；</li>
 *   <li>提供微信导出记录批量登记的跨实例并发防重锁控（基于 {@code edu_print_source_lock} 行锁 + {@code FOR UPDATE} 当前读）与会话已登记统计、历史基准盘点锁定保护、附件存储路径规范化以及多维度文印统计报表聚合。</li>
 * </ul>
 * <p>
 * 依赖的核心组件 / 工具 / 第三方库：
 * <ul>
 *   <li>Spring Framework：{@link Service}、{@link Autowired}（含 {@code required = false} 可选注入以兼容轻量单元测试夹具）、{@link Transactional}（{@code rollbackFor = Exception.class} 声明式事务控制）；</li>
 *   <li>持久层 Mapper：{@link EduPrintRecordMapper}、{@link StockGoodsMapper}、{@link EduTeacherMapper}、{@link EduClassMapper}；</li>
 *   <li>跨模块与系统服务：{@link IStockOutService}（{@code doupi-stock} 模块出库单创建、作废与级联删除）、{@link ISysConfigService}（{@code doupi-system} 模块读取历史基准锁定阈值与纸价/每令张数配置）；</li>
 *   <li>领域模型与工具：{@link EduPrintRecord}、{@link EduTeacher}、{@link EduClass}、{@link StockGoods}、{@link StockOut}、{@link StockOutItem}、{@link com.doupi.edu.domain.vo.EduPrintReportVo}、{@link ServiceException}、{@link DateUtils}、{@link StringUtils}。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * 作为校园办公线上化中“文印室日常登记、微信聊天导入批量审核、耗材精准按张拆零扣减、期末盘点数据防篡改及教务统计大屏”的唯一核心业务实现，直接服务校内文印管理员与教务处行政人员。
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>{@code com.doupi.web.controller.edu.EduPrintRecordController}（{@code doupi-admin} 模块，{@code /edu/record} 路由组下的全部列表、详情、反查、新增、批量新增、修改、完工、作废、错误记录、会话状态与报表接口）；</li>
 *       <li>{@code com.doupi.web.controller.screen.DoupiScreenController}（{@code doupi-admin} 模块，在 {@code buildScreenDataMap()} 中调用 {@link #getPrintReport(EduPrintRecord)} 与 {@link #selectEduPrintRecordList(EduPrintRecord)} 驱动 {@code /screen/data} 与 {@code /screen/stream} 大屏展示）；</li>
 *       <li>{@code com.doupi.edu.EduPrintExtraPaperAndWechatImportTest}（单元测试通过反射注入 Mock 依赖验证额外用纸计算与微信导入防重锁机制）。</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖关系：
 *     <ol>
 *       <li>{@link EduPrintRecordMapper}：读写 {@code edu_print_record}、{@code edu_print_source_lock}，联表查询 {@code sys_user}、{@code edu_teacher}、{@code edu_class}、{@code edu_goods}、{@code edu_stock_out}；</li>
 *       <li>{@link StockGoodsMapper}：查询 {@code edu_goods}（左连 {@code edu_supplier}）用于按纸张类型匹配物品及核验实时总张数；</li>
 *       <li>{@link EduTeacherMapper}：按主键查询 {@code sys_user}（左连 {@code sys_dept}）补全申请教师姓名、年级及首个任教班级；</li>
 *       <li>{@link EduClassMapper}：按主键查询 {@code edu_class} 补全班级名称与年级；</li>
 *       <li>{@link IStockOutService}（{@code StockOutServiceImpl}）：读写 {@code edu_stock_out}、{@code edu_stock_out_item} 及原子更新 {@code edu_goods} 库存；</li>
 *       <li>{@link ISysConfigService}：读取 {@code sys_config} 中的 {@code edu.stock.baseline.maxPrintId}、{@code edu.print.paperPricePerSheet}、{@code edu.print.sheetsPerReam}。</li>
 *     </ol>
 *   </li>
 * </ul>
 * 
 * @author doupi
 * @date 2026-09-25
 */
@Service
public class EduPrintRecordServiceImpl implements IEduPrintRecordService 
{
    /** 印刷登记数据访问 Mapper，负责文印主表 CRUD、来源并发锁控、当前读及多维度统计报表 SQL */
    @Autowired
    private EduPrintRecordMapper eduPrintRecordMapper;

    /** 跨模块出库单业务服务（{@code doupi-stock}），负责文印耗材出库单创建、作废退库及级联删除 */
    @Autowired
    private IStockOutService stockOutService;

    /** 物品档案与库存 Mapper（{@code doupi-stock}），负责纸张物资匹配与实时库存张数校验 */
    @Autowired
    private StockGoodsMapper stockGoodsMapper;

    /** 教职工档案 Mapper（底层映射 {@code sys_user}），负责根据教师 ID 补全姓名、年级与默认任教班级 */
    @Autowired
    private EduTeacherMapper eduTeacherMapper;

    /** 班级档案 Mapper（映射 {@code edu_class}），设为可选注入以兼容未装配班级 Mapper 的单元测试夹具 */
    @Autowired(required = false)
    private EduClassMapper eduClassMapper;

    /** 系统参数配置服务（{@code sys_config}），设为可选注入以保证离线单测未注入时仍可回退默认阈值与单价 */
    @Autowired(required = false)
    private ISysConfigService configService;

    /**
     * 根据主键查询单条印刷登记详细信息
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>直接委托 {@link EduPrintRecordMapper#selectEduPrintRecordByPrintId(Long)} 执行 6 表左连详情查询；</li>
     *   <li>自动带出教师姓名、班级名称/年级、纸张品名、正常出库单号及错误损耗出库单号等扩展展示字段。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验说明：
     * <ul>
     *   <li>事务：不涉及事务（未标注 {@code @Transactional}，纯只读查询）；</li>
     *   <li>权限校验：本层无注解，由上游 {@code EduPrintRecordController#getInfo} 的 {@code @PreAuthorize("@ss.hasPermi('edu:record:query')")} 校验；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>{@code printId} 为 {@code null} 或数据库无对应主键时，Mapper 返回 {@code null}，本方法原样返回且不抛出业务异常；</li>
     *   <li>底层 SQL 按主键查询未限定 {@code del_flag = '0'}，允许历史详情回溯；数据库异常向上透传。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController#getInfo(Long)}（{@code GET /edu/record/{printId}}）；</li>
     *   <li>内部依赖：无额外私有辅助方法调用；</li>
     *   <li>下游交互：{@code EduPrintRecordMapper#selectEduPrintRecordByPrintId(Long)} → 联表查询 {@code edu_print_record}、{@code sys_user}、{@code edu_teacher}、{@code edu_class}、{@code edu_goods}、{@code edu_stock_out}；</li>
     *   <li>返回流向：返回 {@link EduPrintRecord} 至 {@code EduPrintRecordController#getInfo} 封装为 {@code AjaxResult} 响应前端。</li>
     * </ul>
     * 
     * @param printId 印刷登记主键（对应 {@code edu_print_record.print_id}）
     * @return 印刷登记详情实体（含联表扩展字段）；未命中时返回 {@code null}
     */
    @Override
    public EduPrintRecord selectEduPrintRecordByPrintId(Long printId)
    {
        return eduPrintRecordMapper.selectEduPrintRecordByPrintId(printId);
    }

    /**
     * 根据关联耗材出库单 ID 查询关联印刷登记详情
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>委托 {@link EduPrintRecordMapper#selectEduPrintRecordByOutId(Long)} 按 {@code out_id} 检索未删除（{@code del_flag = '0'}）的文印记录；</li>
     *   <li>底层 SQL 通过 {@code limit 1} 限制至多返回一条关联记录，满足仓储出库单反查文印来源的需求。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验说明：
     * <ul>
     *   <li>事务：不涉及事务（纯只读查询）；</li>
     *   <li>权限校验：本层无注解，由上游 {@code EduPrintRecordController#getByOutId} 的 {@code @PreAuthorize("@ss.hasAnyPermi('edu:record:query,stock:out:query,edu:out:query')")} 控制；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>{@code outId} 为 {@code null}、非文印出库单或对应文印已逻辑删除时返回 {@code null}；</li>
     *   <li>底层 SQL 的 {@code limit 1} 可避免历史脏数据导致 MyBatis 抛出 {@code TooManyResultsException}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController#getByOutId(Long)}（{@code GET /edu/record/byOut/{outId}}）；</li>
     *   <li>内部依赖：无额外私有辅助方法调用；</li>
     *   <li>下游交互：{@code EduPrintRecordMapper#selectEduPrintRecordByOutId(Long)} → 联表查询 {@code edu_print_record}、{@code sys_user}、{@code edu_teacher}、{@code edu_class}、{@code edu_goods}、{@code edu_stock_out}；</li>
     *   <li>返回流向：返回 {@link EduPrintRecord} 至控制器封装后供仓储出库模块展示关联文印详情。</li>
     * </ul>
     * 
     * @param outId 出库单主键（对应 {@code edu_print_record.out_id}）
     * @return 关联的印刷登记详情实体；无关联有效记录时返回 {@code null}
     */
    @Override
    public EduPrintRecord selectEduPrintRecordByOutId(Long outId)
    {
        return eduPrintRecordMapper.selectEduPrintRecordByOutId(outId);
    }

    /**
     * 按多维条件查询印刷登记列表
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>将查询条件载体 {@code eduPrintRecord} 透传给 {@link EduPrintRecordMapper#selectEduPrintRecordList(EduPrintRecord)}；</li>
     *   <li>执行动态条件 6 表联查（固定过滤 {@code del_flag = '0'}，默认按 {@code print_time desc, print_id desc} 排序）。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验说明：
     * <ul>
     *   <li>事务：不涉及事务（只读查询）；</li>
     *   <li>权限校验：本层无注解，后台请求由 {@code EduPrintRecordController#list}/{@code export} 的 {@code @PreAuthorize} 控制，大屏端 {@code DoupiScreenController} 为放行聚合接口；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解；当上游列表接口先执行 {@code startPage()} 时，本查询会被 PageHelper 拦截为物理分页。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>传入空属性 {@link EduPrintRecord} 对象时返回全部有效记录；无命中结果时返回空列表；</li>
     *   <li>内部 {@link #selectRegisteredConversationCounts(List)} 亦会传入新建空条件对象调用本方法拉取有效记录做内存统计。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController#list}（{@code GET /edu/record/list}）、{@code EduPrintRecordController#export}（{@code POST /edu/record/export}）、{@code DoupiScreenController#buildScreenDataMap}（{@code GET /screen/data} / {@code GET /screen/stream}）；</li>
     *   <li>内部依赖：无额外私有辅助方法调用；</li>
     *   <li>下游交互：{@code EduPrintRecordMapper#selectEduPrintRecordList(EduPrintRecord)} → 联表查询 {@code edu_print_record}、{@code sys_user}、{@code edu_teacher}、{@code edu_class}、{@code edu_goods}、{@code edu_stock_out}；</li>
     *   <li>返回流向：返回 {@code List<EduPrintRecord>}，流向分页响应组装、双 Sheet 台账 Excel 导出或校园大屏学科统计聚合。</li>
     * </ul>
     * 
     * @param eduPrintRecord 印刷登记查询条件载体（所有过滤字段与 {@code params} 扩展参数均可选）
     * @return 符合条件的印刷登记集合（无数据时为空列表）
     */
    @Override
    public List<EduPrintRecord> selectEduPrintRecordList(EduPrintRecord eduPrintRecord)
    {
        return eduPrintRecordMapper.selectEduPrintRecordList(eduPrintRecord);
    }

    /**
     * 新增单条印刷登记（自动获取来源防重锁、生成耗材出库单并扣减对应纸张库存）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@link #lockSourceRegistration(EduPrintRecord)}：若入参携带微信来源会话 ID 与消息 ID，则对 {@code edu_print_source_lock} 获取 InnoDB 事务级排他行锁；</li>
     *   <li>委托 {@link #doInsertEduPrintRecord(EduPrintRecord, java.util.Set)} 完成来源防重当前读、申请人及用纸规格校验、总耗纸计算、库存核验、创建耗材出库单扣减库存并回写 {@code outId} 后写入 {@code edu_print_record}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验说明：
     * <ul>
     *   <li>事务：标注 {@code @Transactional(rollbackFor = Exception.class)}，确保来源行锁在事务结束前持续持有，且出库单扣库存与文印落库任一异常均整事务回滚；</li>
     *   <li>权限校验：本层无注解，由上游 {@code EduPrintRecordController#add} 的 {@code @PreAuthorize("@ss.hasPermi('edu:record:add')")} 校验；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解，业务校验全部由 {@link #doInsertEduPrintRecord} 手工断言执行。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>并发防重：若多端并发提交同一条微信聊天来源记录，后到事务会在 {@code lockSourceRegistration} 处阻塞至前序事务提交，随后被 {@code assertSourceNotDuplicate} 拦截；</li>
     *   <li>异常触发：来源重复且未确认重印、申请人缺失、学生姓名超长、纸张物品未匹配/不存在、份数 {@code <= 0} 或库存不足时抛出 {@link ServiceException}；</li>
     *   <li>空入参：若 {@code eduPrintRecord} 为 {@code null}，进入 {@link #doInsertEduPrintRecord} 后续字段访问将触发空指针并回滚（正常由 Controller {@code @RequestBody} 保障非空）。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController#add(EduPrintRecord)}（{@code POST /edu/record}）、{@code EduPrintExtraPaperAndWechatImportTest}；</li>
     *   <li>内部依赖：{@link #lockSourceRegistration(EduPrintRecord)} → {@link #doInsertEduPrintRecord(EduPrintRecord, java.util.Set)}；</li>
     *   <li>下游交互：{@code POST /edu/record} → {@code EduPrintRecordMapper}（{@code lockSourceRegistration} / {@code selectSourceRecordsForUpdate} / {@code insertEduPrintRecord}）+ {@code StockGoodsMapper} + {@code EduTeacherMapper} + {@code EduClassMapper} + {@code IStockOutService#insertEduStockOut} → 读写 {@code edu_print_source_lock}、{@code edu_print_record}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}，查询 {@code sys_user}、{@code edu_class}；</li>
     *   <li>返回流向：返回插入受影响行数（正常为 {@code 1}）至控制器封装为 {@code AjaxResult} 响应前端。</li>
     * </ul>
     * 
     * @param eduPrintRecord 待新增的印刷登记实体（须至少提供有效的 {@code teacherId} 或 {@code studentName}、可用纸张信息及大于 {@code 0} 的 {@code printCount}）
     * @return 成功插入的数据库行数（正常为 {@code 1}）；校验或扣库失败时抛出 {@link ServiceException}
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int insertEduPrintRecord(EduPrintRecord eduPrintRecord)
    {
        // 先获取来源会话行锁再进入核心写库流程，确保多端并发保存同一微信来源消息时严格串行校验
        lockSourceRegistration(eduPrintRecord);
        return doInsertEduPrintRecord(eduPrintRecord, null);
    }

    /**
     * 为带有微信来源标识的印刷登记获取数据库级持久化行锁
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>校验 {@code record} 非空且同时具备非空 {@code sourceConversationId} 与 {@code sourceMessageId}（仅手工/非来源导入可跳过）；</li>
     *   <li>去除 {@code sourceConversationId} 首尾空白后，调用 {@link EduPrintRecordMapper#lockSourceRegistration(String)} 执行 {@code INSERT ... ON DUPLICATE KEY UPDATE} 获取该会话对应的 InnoDB 排他行锁。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验说明：
     * <ul>
     *   <li>事务：私有辅助方法无独立 {@code @Transactional}，必须运行在 {@link #insertEduPrintRecord} 或 {@link #insertEduPrintRecordBatch} 开启的数据库事务内，否则语句自动提交会导致锁立即释放；</li>
     *   <li>权限与参数校验：无注解；内部对 {@code record} 及两个来源字段做显式空值判断。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>非微信来源登记（任意来源字段为空）直接静默跳过加锁；</li>
     *   <li>多实例部署保护：采用 InnoDB 锁表行锁而非 Java {@code synchronized}，保证集群多节点并发请求同样互斥；</li>
     *   <li>锁超时异常：高并发等待锁超时时底层抛出数据库锁异常并触发外层事务回滚。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #insertEduPrintRecord(EduPrintRecord)}、{@link #insertEduPrintRecordBatch(List)}；</li>
     *   <li>内部依赖：无额外私有子方法，依赖 {@link StringUtils#isNotEmpty(String)}；</li>
     *   <li>下游交互：{@code EduPrintRecordMapper#lockSourceRegistration(String)} → 写入/锁定 MySQL 表 {@code edu_print_source_lock}；</li>
     *   <li>返回流向：无返回值（{@code void}），通过持有数据库行锁保护后续 {@link #assertSourceNotDuplicate} 的当前读与写入临界区。</li>
     * </ul>
     *
     * @param record 待新增的印刷登记记录（可为 {@code null}，非空来源时对其会话 ID 加行锁）
     */
    private void lockSourceRegistration(EduPrintRecord record)
    {
        if (record != null && StringUtils.isNotEmpty(record.getSourceConversationId())
                && StringUtils.isNotEmpty(record.getSourceMessageId()))
        {
            // InnoDB holds this row lock until the surrounding transaction commits or rolls back.
            // Unlike a Java monitor inside @Transactional, it also protects other server instances.
            eduPrintRecordMapper.lockSourceRegistration(record.getSourceConversationId().trim());
        }
    }

    /**
     * 执行单条印刷登记的核心校验、耗纸核算、出库联动与落库逻辑（供单条与批量新增复用）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li><b>来源防重校验：</b>调用 {@link #assertSourceNotDuplicate(EduPrintRecord, java.util.Set)}，结合 {@code FOR UPDATE} 当前读拦截同一微信消息的重复提交（已确认重印或同批次允许拆分的情况除外）；</li>
     *   <li><b>申请人与基础属性规范化：</b>将非正数的 {@code teacherId} 置 {@code null}，校验“申请教师”与“申请学生”至少填一项，规范化学生姓名（≤100 字符）、默认颜色类别（{@code "黑白"}）及附件存储 URL；</li>
     *   <li><b>用纸物品自动兜底匹配：</b>若未指定 {@code paperGoodsId} 但传入了 {@code paperType}，依次按名称/规格包含 {@code paperType}、纸张分类（{@code "1"}/{@code "3"}/{@code "纸张耗材"}/名称含“纸”）、或首个物品兜底匹配仓储物资；</li>
     *   <li><b>耗纸量与库存校核：</b>校验 {@code printCount > 0}，{@code pageCount <= 0} 兜底为 {@code 1}，默认单面 {@code "1"}，强制叠加模板用纸 1 张 + 预览用纸 1 张计算总耗纸 {@code totalSheets}，核对可用库存总张数（{@code 整箱数 × 换算率 + 散张余量}）是否充足；</li>
     *   <li><b>人员/班级/领用人补全：</b>优先查教师档案补充 {@code teacherDisplayName}、空缺的 {@code grade} 及首个任教 {@code classId}，再查班级档案补充空缺的 {@code className}/{@code grade}，并生成出库领用人标签；</li>
     *   <li><b>出库联动与文印落库：</b>构造 {@code outType = "3"}（耗材出库）出库单调用 {@link IStockOutService#insertEduStockOut(StockOut)} 扣减库存，将返回的 {@code outId} 回写至文印记录，设置默认状态 {@code "0"}（待印刷）与 {@code delFlag = "0"} 后插入数据库；若处于批量场景则记录新生成主键至 {@code currentBatchPrintIds}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验说明：
     * <ul>
     *   <li>事务：私有方法无独立注解，运行在调用方 {@link #insertEduPrintRecord} 或 {@link #insertEduPrintRecordBatch} 的 {@code @Transactional(rollbackFor = Exception.class)} 事务中；</li>
     *   <li>权限与参数校验：无注解，所有必填项、数值边界与业务规则均在此集中校验。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>异常类型与触发条件：抛出 {@link ServiceException}，包括：来源重复提交、教师与学生同时为空、学生姓名超 100 字符、未选择或未匹配到用纸物品、印刷份数 {@code <= 0}、用纸物品不存在、纸张库存不足；</li>
     *   <li>空值与异常容错：{@code teacher.getClassIds()} 首元素非数字时捕获 {@code Exception} 忽略（避免教师脏数据阻断文印登记）；{@code eduTeacherMapper}/{@code eduClassMapper} 判空兼容轻量单测；{@code conversionRate <= 0} 时按 {@code 1} 处理防止除零/零库存误判。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #insertEduPrintRecord(EduPrintRecord)}、{@link #insertEduPrintRecordBatch(List)}；</li>
     *   <li>内部依赖：{@link #assertSourceNotDuplicate}、{@link #normalizeStudentName}、{@link #hasValidTeacherId}、{@link #normalizeAttachmentForStorage}、{@link #resolveApplicantReceiver}；</li>
     *   <li>下游交互：{@code EduPrintRecordMapper#selectSourceRecordsForUpdate} / {@code insertEduPrintRecord} + {@code StockGoodsMapper#selectEduGoodsList} / {@code selectEduGoodsByGoodsId} + {@code EduTeacherMapper#selectEduTeacherByTeacherId} + {@code EduClassMapper#selectEduClassByClassId} + {@code IStockOutService#insertEduStockOut} → 操作表 {@code edu_print_record}、{@code edu_goods}、{@code edu_stock_out}、{@code edu_stock_out_item}，查询 {@code sys_user}、{@code edu_class}；</li>
     *   <li>返回流向：返回插入影响行数给外层单条/批量新增方法累加或返回，同时将生成的 {@code printId} 写入 {@code currentBatchPrintIds}（非空时）以供同批次后续记录防重识别。</li>
     * </ul>
     *
     * @param eduPrintRecord       待新增的印刷登记实体（方法内部会补全规范化字段、耗纸计算结果及关联 {@code outId}）
     * @param currentBatchPrintIds 同批次已插入的印刷登记主键集合（单条新增时传 {@code null}；批量新增时传入可变 {@code Set} 用于区分同批试卷/答案拆分兄弟记录）
     * @return 本条记录插入 {@code edu_print_record} 的受影响行数（正常为 {@code 1}）
     */
    private int doInsertEduPrintRecord(EduPrintRecord eduPrintRecord, java.util.Set<Long> currentBatchPrintIds)
    {
        // 保存时校验重复来源（防止两个页面并发或先后保存同一条聊天消息候选，绕过“选择重印”确认并重复扣库存）
        assertSourceNotDuplicate(eduPrintRecord, currentBatchPrintIds);

        // 校验申请教师与申请学生至少填写一项（学生直接填写姓名，无需建档）；前端传 0 或负数时视为未选教师
        if (eduPrintRecord.getTeacherId() != null && eduPrintRecord.getTeacherId() <= 0)
        {
            eduPrintRecord.setTeacherId(null);
        }
        String normalizedStudentName = normalizeStudentName(eduPrintRecord.getStudentName());
        boolean hasTeacher = hasValidTeacherId(eduPrintRecord.getTeacherId());
        boolean hasStudent = StringUtils.isNotEmpty(normalizedStudentName);
        if (!hasTeacher && !hasStudent)
        {
            throw new ServiceException("申请教师和申请学生请至少填写一项！");
        }
        // 统一将 null 学生姓名落库为空串，避免数据库非空或前端展示 null 字样
        eduPrintRecord.setStudentName(normalizedStudentName != null ? normalizedStudentName : "");

        // 未显式指定印刷颜色时默认按成本较低的“黑白”登记
        if (StringUtils.isEmpty(eduPrintRecord.getColorCategory()))
        {
            eduPrintRecord.setColorCategory("黑白");
        }
        eduPrintRecord.setAttachment(normalizeAttachmentForStorage(eduPrintRecord.getAttachment()));

        // 当调用方（如早期导入或简化表单）未传纸张物品 ID 但给出了纸张型号时，按三级优先级自动匹配仓储物资
        if (eduPrintRecord.getPaperGoodsId() == null && StringUtils.isNotEmpty(eduPrintRecord.getPaperType()))
        {
            StockGoods query = new StockGoods();
            List<StockGoods> allGoods = stockGoodsMapper.selectEduGoodsList(query);
            if (allGoods != null && !allGoods.isEmpty())
            {
                String pType = eduPrintRecord.getPaperType().toUpperCase();
                StockGoods matched = null;
                // 第一优先级：物品名称或规格型号中直接包含目标纸张类型（如 A4、8K）
                for (StockGoods g : allGoods)
                {
                    String name = g.getGoodsName() != null ? g.getGoodsName().toUpperCase() : "";
                    String spec = g.getSpec() != null ? g.getSpec().toUpperCase() : "";
                    if (name.contains(pType) || spec.contains(pType))
                    {
                        matched = g;
                        break;
                    }
                }
                // 第二优先级：未精确命中型号时，回退匹配属于纸张耗材分类或品名含“纸”的物资
                if (matched == null)
                {
                    for (StockGoods g : allGoods)
                    {
                        String cat = g.getCategory() != null ? g.getCategory() : "";
                        String name = g.getGoodsName() != null ? g.getGoodsName() : "";
                        if ("1".equals(cat) || "3".equals(cat) || "纸张耗材".equals(cat) || name.contains("纸"))
                        {
                            matched = g;
                            break;
                        }
                    }
                }
                // 第三优先级：仓库中无明确纸张标记时取第一件物品兜底，避免流程完全阻塞
                if (matched == null)
                {
                    matched = allGoods.get(0);
                }
                eduPrintRecord.setPaperGoodsId(matched.getGoodsId());
            }
        }
        if (eduPrintRecord.getPaperGoodsId() == null)
        {
            throw new ServiceException("必须选择用纸物品！请在仓储物资中添加对应纸张耗材");
        }
        if (eduPrintRecord.getPrintCount() == null || eduPrintRecord.getPrintCount() <= 0)
        {
            throw new ServiceException("印刷份数必须大于0！");
        }

        // 校验并计算每份页数与消耗总用纸量（支持单页印刷与双页印刷）
        Long pageCount = eduPrintRecord.getPageCount();
        if (pageCount == null || pageCount <= 0)
        {
            // 未填写或非法页数兜底按 1 页处理，保证后续耗纸换算至少为 1 张/份
            pageCount = 1L;
            eduPrintRecord.setPageCount(1L);
        }
        // 默认按“1-单页印刷”计算，避免空值导致单双面判断失真
        String printSide = StringUtils.isNotEmpty(eduPrintRecord.getPrintSide()) ? eduPrintRecord.getPrintSide() : "1";
        eduPrintRecord.setPrintSide(printSide);

        // 新登记由后端强制设置：模板用纸 1 张、印刷预览用纸 1 张（防止前端篡改或漏传额外损耗）
        long templatePaperCount = 1L;
        long previewPaperCount = 1L;
        eduPrintRecord.setTemplatePaperCount(templatePaperCount);
        eduPrintRecord.setPreviewPaperCount(previewPaperCount);

        // 每份耗纸张数：单页印刷为每份 pageCount 张；双页印刷通过 (pageCount + 1) / 2 实现向上取整（奇数页末页仍占 1 张纸）
        long sheetsPerCopy = "2".equals(printSide) ? ((pageCount + 1) / 2) : pageCount;
        long formalSheets = eduPrintRecord.getPrintCount() * sheetsPerCopy;
        long extraSheets = templatePaperCount + previewPaperCount;
        long totalSheets = formalSheets + extraSheets;
        eduPrintRecord.setTotalPages(totalSheets);

        String sideDesc = "2".equals(printSide) ? "双页印刷" : "单页印刷";

        // 校验纸张库存
        StockGoods paperGoods = stockGoodsMapper.selectEduGoodsByGoodsId(eduPrintRecord.getPaperGoodsId());
        if (paperGoods == null)
        {
            throw new ServiceException("选中的用纸物品不存在！");
        }
        long currentStock = paperGoods.getStockNum() == null ? 0L : paperGoods.getStockNum();
        // 换算率小于等于 0 时按 1 处理，防止未配置换算率时把整包库存算成 0
        long conversionRate = paperGoods.getConversionRate() != null && paperGoods.getConversionRate() > 0 ? paperGoods.getConversionRate() : 1L;
        long remainSheets = paperGoods.getRemainSheets() == null ? 0L : paperGoods.getRemainSheets();
        // 实际库存总张数 = 整箱数 × 转换率 + 散张余量
        long totalStockNum = currentStock * conversionRate + remainSheets;
        if (totalStockNum < totalSheets)
        {
            throw new ServiceException("用纸【" + paperGoods.getGoodsName() + "】库存不足，当前库存为 " + totalStockNum
                    + " 张，本次印刷总耗纸需求为 " + totalSheets + " 张（" + eduPrintRecord.getPrintCount() + "份 × 每份" + pageCount + "页[" + sideDesc + "，耗纸" + sheetsPerCopy + "张/份] = " + formalSheets + "张 + 模板" + templatePaperCount + "张 + 预览" + previewPaperCount + "张）！");
        }

        // 获取申请教师姓名并优先从教师档案补全年级与班级；若仅填写申请学生则以学生姓名作为领用人
        String teacherDisplayName = StringUtils.isNotEmpty(eduPrintRecord.getTeacherName()) ? eduPrintRecord.getTeacherName().trim() : "";
        if (eduPrintRecord.getTeacherId() != null && eduTeacherMapper != null)
        {
            EduTeacher teacher = eduTeacherMapper.selectEduTeacherByTeacherId(eduPrintRecord.getTeacherId());
            if (teacher != null)
            {
                teacherDisplayName = teacher.getTeacherName();
                if (StringUtils.isEmpty(eduPrintRecord.getGrade()) && StringUtils.isNotEmpty(teacher.getGrade()))
                {
                    eduPrintRecord.setGrade(teacher.getGrade());
                }
                // 仅当调用方既未传 classId 也未传 className 时，才从教师任教班级串取第一个班级作为默认值
                if (eduPrintRecord.getClassId() == null
                        && StringUtils.isEmpty(eduPrintRecord.getClassName())
                        && StringUtils.isNotEmpty(teacher.getClassIds()))
                {
                    try
                    {
                        String firstClassId = teacher.getClassIds().split(",")[0].trim();
                        eduPrintRecord.setClassId(Long.parseLong(firstClassId));
                    }
                    // 教师档案中 classIds 格式异常时静默降级，避免阻断文印核心登记流程
                    catch (Exception ignored) {}
                }
            }
        }
        String receiver = resolveApplicantReceiver(teacherDisplayName, normalizedStudentName);
        if (eduPrintRecord.getClassId() != null && eduPrintRecord.getClassId() > 0 && eduClassMapper != null)
        {
            EduClass ec = eduClassMapper.selectEduClassByClassId(eduPrintRecord.getClassId());
            if (ec != null)
            {
                if (StringUtils.isEmpty(eduPrintRecord.getClassName()))
                {
                    eduPrintRecord.setClassName(ec.getClassName());
                }
                if (StringUtils.isEmpty(eduPrintRecord.getGrade()) && StringUtils.isNotEmpty(ec.getGrade()))
                {
                    eduPrintRecord.setGrade(ec.getGrade());
                }
            }
        }

        // 经办人按「传入 operator -> createBy -> 默认“文印管理员”」三级回退，兼容无登录上下文或单测调用
        String op = StringUtils.isNotEmpty(eduPrintRecord.getOperator()) ? eduPrintRecord.getOperator() : (StringUtils.isNotEmpty(eduPrintRecord.getCreateBy()) ? eduPrintRecord.getCreateBy() : "文印管理员");
        if (eduPrintRecord.getPrintTime() == null)
        {
            eduPrintRecord.setPrintTime(DateUtils.getNowDate());
        }
        if (StringUtils.isEmpty(eduPrintRecord.getOperator()))
        {
            eduPrintRecord.setOperator(op);
        }

        // 1. 自动生成一条「耗材出库」（out_type = '3'）类型的出库单（出库数量 = 正式印刷耗纸 + 模板1张 + 预览1张）
        StockOut stockOut = new StockOut();
        stockOut.setOutType("3"); // 3-耗材出库
        stockOut.setReceiver(receiver);
        stockOut.setOperator(op);
        stockOut.setOutTime(eduPrintRecord.getPrintTime());
        stockOut.setRemark("关联印刷登记【" + eduPrintRecord.getPrintName() + "】用纸出库(" + eduPrintRecord.getPrintCount() + "份 × 每份" + pageCount + "页[" + sideDesc + "] = " + formalSheets + "张 + 模板" + templatePaperCount + "张 + 预览" + previewPaperCount + "张 = " + totalSheets + "张)");

        List<StockOutItem> items = new ArrayList<>();
        StockOutItem item = new StockOutItem();
        item.setGoodsId(eduPrintRecord.getPaperGoodsId());
        item.setQuantity(totalSheets);
        items.add(item);
        stockOut.setItemList(items);

        // 调用出库服务（内部有强制事务保证单据生成与库存扣减）
        stockOutService.insertEduStockOut(stockOut);

        // 2. 回写关联出库单ID到印刷登记
        eduPrintRecord.setOutId(stockOut.getOutId());
        if (StringUtils.isEmpty(eduPrintRecord.getStatus()))
        {
            eduPrintRecord.setStatus("0"); // 默认 0-待印刷
        }
        eduPrintRecord.setDelFlag("0");
        if (eduPrintRecord.getPrintTime() == null)
        {
            eduPrintRecord.setPrintTime(DateUtils.getNowDate());
        }
        eduPrintRecord.setCreateTime(DateUtils.getNowDate());

        int rows = eduPrintRecordMapper.insertEduPrintRecord(eduPrintRecord);
        if (currentBatchPrintIds != null && eduPrintRecord.getPrintId() != null)
        {
            // 记录本批次已入库主键，使同一批拆分保存的试卷与答案记录能在 assertSourceNotDuplicate 中识别彼此
            currentBatchPrintIds.add(eduPrintRecord.getPrintId());
        }
        return rows;
    }

    /**
     * 校验同一微信来源会话与消息是否已有有效登记（未确认重印时禁止重复入库扣纸）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>若 {@code candidate} 为空、已显式设置 {@code reprintConfirmed = true}，或来源会话 ID / 消息 ID 任意为空，则跳过防重校验；</li>
     *   <li>在已持有来源行锁的前提下，调用 {@link EduPrintRecordMapper#selectSourceRecordsForUpdate(String)} 执行 {@code FOR UPDATE} 当前读，确保读取到等锁期间其他事务最新提交的同会话有效记录；</li>
     *   <li>遍历同会话有效记录（排除已作废 {@code status = "2"} 与已删除 {@code delFlag = "2"}）：
     *     <ul>
     *       <li>若命中 {@code currentBatchPrintIds}（同一批量拆分保存批次内的兄弟记录，如试卷与答案拆分），仅当完整 {@code sourceMessageId}（含 {@code #answer} 后缀）完全相同时拦截，允许共享基础消息 ID；</li>
     *       <li>若为跨批次/已有记录，则调用 {@link #sourceMessageTokensOverlap(String, String)} 比对去后缀后的消息 Token 集合，存在任意交集即抛出 {@link ServiceException} 阻断重复登记。</li>
     *     </ul>
     *   </li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验说明：
     * <ul>
     *   <li>事务：私有方法无独立注解，必须在调用方 {@code @Transactional} 事务且持有 {@code lockSourceRegistration} 行锁后执行；</li>
     *   <li>权限与参数校验：无注解，对 {@code null} 入参及空白字段均做安全跳过。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>异常类型：{@link ServiceException}，触发条件为同批次完全相同完整消息 ID，或非同批次存在基础消息 Token 重叠且未勾选“选择重印”；</li>
     *   <li>隔离级别保护：MySQL 默认 {@code REPEATABLE READ} 下普通 {@code SELECT} 无法读到等锁期间刚提交的数据，必须依赖 {@code FOR UPDATE} 当前读；</li>
     *   <li>作废允许重录：已作废或已删除的历史记录自动忽略，确保单据作废后该微信消息可重新登记。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #doInsertEduPrintRecord(EduPrintRecord, java.util.Set)}；</li>
     *   <li>内部依赖：{@link #sourceMessageTokensOverlap(String, String)}；</li>
     *   <li>下游交互：{@code EduPrintRecordMapper#selectSourceRecordsForUpdate(String)} → 当前读查询 MySQL 表 {@code edu_print_record}；</li>
     *   <li>返回流向：无返回值（{@code void}），校验通过则继续后续扣库落库，失败则抛出 {@link ServiceException} 中断并回滚事务。</li>
     * </ul>
     *
     * @param candidate            待校验的印刷登记候选实体
     * @param currentBatchPrintIds 同批次已插入的主键集合（单条新增时为 {@code null}）
     */
    private void assertSourceNotDuplicate(EduPrintRecord candidate, java.util.Set<Long> currentBatchPrintIds)
    {
        if (candidate == null || Boolean.TRUE.equals(candidate.getReprintConfirmed()))
        {
            return;
        }
        String convId = candidate.getSourceConversationId();
        String msgId = candidate.getSourceMessageId();
        if (StringUtils.isEmpty(convId) || StringUtils.isEmpty(msgId))
        {
            return;
        }
        // A locking/current read must see commits made while waiting for the source lock,
        // even if the enclosing transaction already has a REPEATABLE READ snapshot.
        // 在 REPEATABLE READ 事务下必须通过 FOR UPDATE 当前读获取最新已提交快照，否则并发等锁后仍会漏判刚刚提交的记录
        List<EduPrintRecord> existingList = eduPrintRecordMapper.selectSourceRecordsForUpdate(convId.trim());
        if (existingList == null || existingList.isEmpty())
        {
            return;
        }
        for (EduPrintRecord existing : existingList)
        {
            if (existing == null || "2".equals(existing.getStatus()) || "2".equals(existing.getDelFlag()))
            {
                continue;
            }
            String existingConvId = existing.getSourceConversationId() != null ? existing.getSourceConversationId().trim() : "";
            if (!convId.trim().equals(existingConvId))
            {
                continue;
            }
            boolean isSameBatchSibling = currentBatchPrintIds != null && existing.getPrintId() != null && currentBatchPrintIds.contains(existing.getPrintId());
            if (isSameBatchSibling)
            {
                // 同一拆分批次内的试卷与答案允许共享基础消息ID，但不能连完整消息标识（含 #answer）都完全相同
                if (msgId.trim().equals(existing.getSourceMessageId() != null ? existing.getSourceMessageId().trim() : ""))
                {
                    throw new ServiceException("同一批次内包含重复的微信来源消息登记（单据 #" + existing.getPrintId() + "）！");
                }
                continue;
            }
            if (sourceMessageTokensOverlap(msgId, existing.getSourceMessageId()))
            {
                throw new ServiceException("该微信聊天记录已登记（单据 #" + existing.getPrintId()
                        + "），请勿重复提交！如需再次印刷，请在候选中点击「选择重印」后再保存。");
            }
        }
    }

    /**
     * 判断候选消息标识与已登记消息标识在归一化 Token 维度是否存在重叠
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>若任意一方消息标识为空则返回 {@code false}；</li>
     *   <li>分别调用 {@link #splitNormalizedSourceTokens(String)} 将逗号分隔的复合消息 ID 拆分为去除了 {@code #answer} 后缀的 Token 集合；</li>
     *   <li>逐一判断候选集合中是否存在元素命中已登记集合，命中即返回 {@code true}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验说明：无事务、权限及框架校验注解，纯内存字符串集合比对。
     * <p>
     * 边界情况与异常处理：对空字符串或 {@code null} 入参安全返回 {@code false}，不抛异常。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #assertSourceNotDuplicate(EduPrintRecord, java.util.Set)}；</li>
     *   <li>内部依赖：{@link #splitNormalizedSourceTokens(String)}、{@link StringUtils#isEmpty(String)}；</li>
     *   <li>下游交互：无数据库与外部接口调用；</li>
     *   <li>返回流向：返回布尔值给 {@link #assertSourceNotDuplicate} 决定是否拦截重复提交。</li>
     * </ul>
     *
     * @param candidateMsgId 待登记候选记录的 {@code sourceMessageId}（可能为逗号分隔的多条消息 ID 或带 {@code #answer} 后缀）
     * @param recordedMsgId  数据库中已登记记录的 {@code sourceMessageId}
     * @return 存在至少一个重叠的基础消息 Token 时返回 {@code true}，否则返回 {@code false}
     */
    private boolean sourceMessageTokensOverlap(String candidateMsgId, String recordedMsgId)
    {
        if (StringUtils.isEmpty(candidateMsgId) || StringUtils.isEmpty(recordedMsgId))
        {
            return false;
        }
        java.util.Set<String> cTokens = splitNormalizedSourceTokens(candidateMsgId);
        java.util.Set<String> rTokens = splitNormalizedSourceTokens(recordedMsgId);
        for (String ct : cTokens)
        {
            if (rTokens.contains(ct))
            {
                return true;
            }
        }
        return false;
    }

    /**
     * 将逗号分隔的来源消息 ID 字符串拆分为去除 {@code #answer} 拆分标记后的标准 Token 集合
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>按英文逗号 {@code ","} 切分原始来源消息串（兼容多条微信消息合并生成一条文印候选的情况）；</li>
     *   <li>去除每个片段首尾空白，并剥离末尾的 {@code "#answer"} 后缀（试卷与答案拆分时答案项会追加该后缀以区分同一批兄弟单）；</li>
     *   <li>过滤空串后收集至 {@link java.util.HashSet} 返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验说明：无事务与校验注解，纯内存工具方法（调用前需确保 {@code raw} 非空）。
     * <p>
     * 边界情况与异常处理：忽略空白分段及连续逗号产生的空串；假定调用方 {@link #sourceMessageTokensOverlap} 已完成 {@code raw} 非空检查。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #sourceMessageTokensOverlap(String, String)}；</li>
     *   <li>内部依赖：JDK {@link String#split(String)}、{@link String#replaceFirst(String, String)}；</li>
     *   <li>下游交互：无数据库与外部接口调用；</li>
     *   <li>返回流向：返回归一化 Token {@code Set<String>} 供上层做交集检测。</li>
     * </ul>
     *
     * @param raw 原始来源消息 ID 字符串（非 {@code null}）
     * @return 归一化后的基础消息 ID 集合
     */
    private java.util.Set<String> splitNormalizedSourceTokens(String raw)
    {
        java.util.Set<String> tokens = new java.util.HashSet<>();
        for (String part : raw.split(","))
        {
            // 剥离试卷/答案拆分时追加的 #answer 后缀，使跨批次重复检查能够还原到同一原始消息 ID 进行比对
            String p = part.trim().replaceFirst("#answer$", "");
            if (!p.isEmpty())
            {
                tokens.add(p);
            }
        }
        return tokens;
    }

    /**
     * 批量新增印刷登记（同一事务，用于试卷和答案拆分为两条登记时原子保存，避免只保存一半）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>校验入参集合 {@code eduPrintRecords} 非 {@code null} 且非空，遍历检查不存在 {@code null} 元素；</li>
     *   <li>将所有带微信来源会话与消息 ID 的记录收集至按会话 ID 字典序排列的 {@link java.util.TreeMap}，按固定顺序调用 {@link #lockSourceRegistration} 加行锁，消除多批并发交叉加锁引发的死锁；</li>
     *   <li>初始化同批主键跟踪集合 {@code currentBatchPrintIds}，逐条调用 {@link #doInsertEduPrintRecord(EduPrintRecord, java.util.Set)} 完成防重、耗纸扣库与落库，累加总插入行数并返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验说明：
     * <ul>
     *   <li>事务：标注 {@code @Transactional(rollbackFor = Exception.class)}，整批任意记录校验失败、库存不足或发生异常时全部回滚（含前序已扣减的库存与出库单）；</li>
     *   <li>权限校验：本层无注解，由上游 {@code EduPrintRecordController#addBatch} 的 {@code @PreAuthorize("@ss.hasPermi('edu:record:add')")} 校验；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解，集合及元素非空由方法内显式校验。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>空列表或含 {@code null} 元素：直接抛出 {@link ServiceException}；</li>
     *   <li>死锁规避：借助 {@code TreeMap} 保证不同批量请求对多会话加锁顺序全局一致；同一会话在 {@code TreeMap} 中自动去重仅加锁一次；</li>
     *   <li>同批累计库存校验：第 1 条扣库成功后第 2 条若导致余量不足，抛出 {@link ServiceException} 并回滚整批，防止“试卷入库、答案失败”。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController#addBatch(List)}（{@code POST /edu/record/batch}）、{@code EduPrintExtraPaperAndWechatImportTest}；</li>
     *   <li>内部依赖：{@link #lockSourceRegistration(EduPrintRecord)} → {@link #doInsertEduPrintRecord(EduPrintRecord, java.util.Set)}；</li>
     *   <li>下游交互：{@code POST /edu/record/batch} → {@code EduPrintRecordMapper} + {@code StockGoodsMapper} + {@code EduTeacherMapper} + {@code EduClassMapper} + {@code IStockOutService#insertEduStockOut} → 事务性写入 {@code edu_print_source_lock}、{@code edu_print_record}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}；</li>
     *   <li>返回流向：返回批量插入总行数至控制器封装为 {@code AjaxResult} 响应前端。</li>
     * </ul>
     *
     * @param eduPrintRecords 待批量新增的印刷登记实体集合（非空且不可包含 {@code null} 元素）
     * @return 成功插入数据库的总记录行数；任一条失败则抛出 {@link ServiceException} 并整批回滚
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int insertEduPrintRecordBatch(List<EduPrintRecord> eduPrintRecords)
    {
        if (eduPrintRecords == null || eduPrintRecords.isEmpty())
        {
            throw new ServiceException("批量新增的印刷登记记录不能为空！");
        }
        // Lock every source before processing a batch, in a consistent order to avoid
        // opposite-order batches deadlocking on their source rows.
        // 按 sourceConversationId 字典序（TreeMap）统一前置加锁，杜绝两个并发批次按相反会话顺序加锁导致的 InnoDB 死锁
        java.util.SortedMap<String, EduPrintRecord> sources = new java.util.TreeMap<>();
        for (EduPrintRecord record : eduPrintRecords)
        {
            if (record == null) throw new ServiceException("批量新增的印刷登记记录不能为空！");
            if (StringUtils.isNotEmpty(record.getSourceConversationId()) && StringUtils.isNotEmpty(record.getSourceMessageId()))
                sources.put(record.getSourceConversationId().trim(), record);
        }
        sources.values().forEach(this::lockSourceRegistration);
        int totalInserted = 0;
        java.util.Set<Long> currentBatchPrintIds = new java.util.HashSet<>();
        for (EduPrintRecord record : eduPrintRecords)
        {
            if (record == null)
            {
                throw new ServiceException("印刷登记记录不能为空！");
            }
            totalInserted += doInsertEduPrintRecord(record, currentBatchPrintIds);
        }
        return totalInserted;
    }

    /**
     * 统计微信导出会话已登记的有效记录数
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>创建保序 {@link java.util.LinkedHashMap}，若传入 {@code conversationIds} 则先为每个非空会话 ID 初始化计数 {@code 0}；</li>
     *   <li>查询全部未删除印刷登记记录（{@link EduPrintRecordMapper#selectEduPrintRecordList}）；</li>
     *   <li>遍历结果集，跳过空对象、已作废（{@code status = "2"}）、已删除（{@code delFlag = "2"}）及无 {@code sourceConversationId} 的手工记录；</li>
     *   <li>若指定了 {@code conversationIds} 过滤集合则仅统计集合内命中的会话，累加各会话的有效登记数并返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验说明：
     * <ul>
     *   <li>事务：不涉及事务（纯只读查询与内存聚合）；</li>
     *   <li>权限校验：本层无注解，由上游 {@code EduPrintRecordController#wechatExportStatus} 的 {@code @PreAuthorize("@ss.hasAnyPermi('edu:record:list,edu:record:add')")} 校验；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>{@code conversationIds} 为 {@code null} 或空集合时，不过滤会话范围，返回库中所有含来源会话 ID 的有效登记统计；</li>
     *   <li>Mapper 返回 {@code null} 时安全返回已初始化（全 0 或空）的 {@code counts} 映射；</li>
     *   <li>已作废或已删除的登记记录不计入有效数，保证作废后微信导出会话状态即时恢复为可重新登记。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController#wechatExportStatus(java.util.Map)}（{@code POST /edu/record/wechat-export/status}）；</li>
     *   <li>内部依赖：无额外私有子方法，依赖 {@link StringUtils#isNotEmpty(String)}；</li>
     *   <li>下游交互：{@code EduPrintRecordMapper#selectEduPrintRecordList(EduPrintRecord)} → 查询 MySQL 表 {@code edu_print_record}（联表 {@code sys_user}、{@code edu_teacher}、{@code edu_class}、{@code edu_goods}、{@code edu_stock_out}）；</li>
     *   <li>返回流向：返回 {@code Map<String, Integer>} 至控制器封装后响应前端渲染导出目录会话的“已登记数量”徽标。</li>
     * </ul>
     *
     * @param conversationIds 待统计的微信导出会话 ID 列表（可为 {@code null} 或空集合，为空时统计全部有效来源会话）
     * @return 会话 ID 到有效登记条数的保序映射（传入列表中的未命中会话对应值为 {@code 0}）
     */
    @Override
    public java.util.Map<String, Integer> selectRegisteredConversationCounts(List<String> conversationIds)
    {
        // 使用 LinkedHashMap 保持与前端传入会话列表一致的顺序，并预先填 0 确保未命中的会话也有明确键值
        java.util.Map<String, Integer> counts = new java.util.LinkedHashMap<>();
        if (conversationIds != null)
        {
            for (String cid : conversationIds)
            {
                if (StringUtils.isNotEmpty(cid))
                {
                    counts.put(cid, 0);
                }
            }
        }
        EduPrintRecord query = new EduPrintRecord();
        List<EduPrintRecord> records = eduPrintRecordMapper.selectEduPrintRecordList(query);
        if (records == null)
        {
            return counts;
        }
        // 仅当调用方传入了非空过滤名单时启用 Set 过滤；为空列表/null 时统计全量有效来源会话
        java.util.Set<String> filterSet = (conversationIds != null && !conversationIds.isEmpty())
                ? new java.util.HashSet<>(conversationIds) : null;
        for (EduPrintRecord r : records)
        {
            if (r == null || "2".equals(r.getStatus()) || "2".equals(r.getDelFlag()))
            {
                continue;
            }
            String cid = r.getSourceConversationId();
            if (StringUtils.isEmpty(cid))
            {
                continue;
            }
            if (filterSet != null && !filterSet.contains(cid))
            {
                continue;
            }
            counts.put(cid, counts.getOrDefault(cid, 0) + 1);
        }
        return counts;
    }

    /**
     * 修改印刷登记（待印刷状态下若耗纸参数变更，自动同步作废旧出库单并创建新出库单）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>根据 {@code printId} 查询原记录 {@code old}，不存在则抛出 {@link ServiceException}；</li>
     *   <li>强制沿用原记录固化的 {@code templatePaperCount} 与 {@code previewPaperCount}（历史旧记录为 {@code 0}，新记录为 {@code 1+1}），防止编辑旧单据时暗中补扣额外用纸；</li>
     *   <li>规范化颜色类别（为空继承原值）、学生姓名（≤100 字符）及教师清空标记（{@code teacherId <= 0} 时置 {@code null} 并设 {@code clearTeacher = true}）；</li>
     *   <li>若处于非完工/作废变更且修改了申请人信息，校验变更后的有效教师与学生姓名不能同时为空；</li>
     *   <li>仅当原状态为 {@code "0"}（待印刷）、本次非完工/作废变更且存在关联出库单 {@code outId} 时，合并新旧用纸与份数参数重算总耗纸 {@code newTotalSheets}：
     *     <ul>
     *       <li>若用纸物品或总耗纸张数发生变化：先调用 {@link IStockOutService#cancelEduStockOut} 作废旧出库单回退库存 → 校验新纸张库存充足 → 新建 {@code outType = "3"} 出库单扣减库存 → 回写新 {@code outId} 与更新后的用纸参数；</li>
     *       <li>否则仅同步更新 {@code totalPages}。</li>
     *     </ul>
     *   </li>
     *   <li>规范化附件存储路径，按需依据 {@code classId} 补全空缺的 {@code className} 与 {@code grade}，刷新 {@code updateTime} 并更新数据库。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验说明：
     * <ul>
     *   <li>事务：标注 {@code @Transactional(rollbackFor = Exception.class)}，保证旧出库单退库、新出库单扣库存与文印主表更新原子一致；</li>
     *   <li>权限校验：本层无注解，由上游 {@code EduPrintRecordController#edit} 与 {@code EduPrintRecordController#complete} 的 {@code @PreAuthorize("@ss.hasPermi('edu:record:edit')")} 校验；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解，关键约束在方法内部手工断言。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>异常触发：抛出 {@link ServiceException}，包括：记录不存在、编辑态下申请人均被清空、学生姓名超 100 字符、印刷份数 {@code <= 0}、新选纸张不存在或回退后可用库存仍不足；</li>
     *   <li>状态保护：原单已完工（{@code "1"}）/已作废（{@code "2"}），或本次是“完成印刷/作废”调用时，绝不触碰关联出库单与库存；</li>
     *   <li>增量更新兼容：前端仅传局部字段时自动合并旧记录字段后再比对耗纸差异，{@code attachment} 仅在非 {@code null} 时执行路径规范化。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController#edit(EduPrintRecord)}（{@code PUT /edu/record}）、{@code EduPrintRecordController#complete(EduPrintRecord)}（{@code PUT /edu/record/complete}）、{@code EduPrintExtraPaperAndWechatImportTest}；</li>
     *   <li>内部依赖：{@link #normalizeStudentName(String)}、{@link #hasValidTeacherId(Long)}、{@link #resolveApplicantReceiver(String, String)}、{@link #normalizeAttachmentForStorage(String)}；</li>
     *   <li>下游交互：{@code EduPrintRecordMapper#selectEduPrintRecordByPrintId} / {@code updateEduPrintRecord} +（耗纸变化时）{@code IStockOutService#cancelEduStockOut} / {@code insertEduStockOut} + {@code StockGoodsMapper#selectEduGoodsByGoodsId} + {@code EduTeacherMapper#selectEduTeacherByTeacherId} + {@code EduClassMapper#selectEduClassByClassId} → 读写 {@code edu_print_record}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}；</li>
     *   <li>返回流向：返回更新影响行数（正常为 {@code 1}）至控制器封装为 {@code AjaxResult} 响应前端。</li>
     * </ul>
     * 
     * @param eduPrintRecord 待修改的印刷登记实体（须包含有效 {@code printId}，其余字段按增量更新规则传入）
     * @return 更新受影响行数（正常为 {@code 1}）；校验或库存不足时抛出 {@link ServiceException} 并回滚事务
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateEduPrintRecord(EduPrintRecord eduPrintRecord)
    {
        EduPrintRecord old = eduPrintRecordMapper.selectEduPrintRecordByPrintId(eduPrintRecord.getPrintId());
        if (old == null)
        {
            throw new ServiceException("印刷登记记录不存在！");
        }

        // 保留该记录原保存的模板用纸与预览用纸张数（历史记录为 0，不暗中补扣；新记录为 1+1）
        long savedTemplatePaper = old.getTemplatePaperCount() != null ? old.getTemplatePaperCount() : 0L;
        long savedPreviewPaper = old.getPreviewPaperCount() != null ? old.getPreviewPaperCount() : 0L;
        long savedExtraSheets = savedTemplatePaper + savedPreviewPaper;
        eduPrintRecord.setTemplatePaperCount(savedTemplatePaper);
        eduPrintRecord.setPreviewPaperCount(savedPreviewPaper);

        if (StringUtils.isEmpty(eduPrintRecord.getColorCategory()) && old != null)
        {
            eduPrintRecord.setColorCategory(old.getColorCategory());
        }

        if (eduPrintRecord.getStudentName() != null)
        {
            eduPrintRecord.setStudentName(normalizeStudentName(eduPrintRecord.getStudentName()));
        }
        // 前端传 teacherId <= 0 表示清空原申请教师，需要打上 clearTeacher 标记让 MyBatis XML 显式将 teacher_id 置为 NULL
        if (eduPrintRecord.getTeacherId() != null && eduPrintRecord.getTeacherId() <= 0)
        {
            eduPrintRecord.setTeacherId(null);
            eduPrintRecord.setClearTeacher(Boolean.TRUE);
        }

        // 只有待印刷状态下的编辑才允许修改库存相关字段；完成印刷(status='1')或已作废(status='2')不再次扣纸或碰库存
        boolean isCompletingOrCancelling = "1".equals(eduPrintRecord.getStatus()) || "2".equals(eduPrintRecord.getStatus());

        // 结合本次更新意图与历史旧值计算更新后的有效申请人，防止出现教师和学生均被清空的无效单据
        Long effectiveTeacherId = Boolean.TRUE.equals(eduPrintRecord.getClearTeacher())
                ? null
                : (eduPrintRecord.getTeacherId() != null ? eduPrintRecord.getTeacherId() : old.getTeacherId());
        String effectiveStudentName = eduPrintRecord.getStudentName() != null
                ? eduPrintRecord.getStudentName()
                : (old.getStudentName() != null ? old.getStudentName().trim() : "");
        boolean applicantModified = eduPrintRecord.getTeacherId() != null
                || Boolean.TRUE.equals(eduPrintRecord.getClearTeacher())
                || eduPrintRecord.getStudentName() != null;
        if (!isCompletingOrCancelling && applicantModified
                && !hasValidTeacherId(effectiveTeacherId) && StringUtils.isEmpty(effectiveStudentName))
        {
            throw new ServiceException("申请教师和申请学生请至少填写一项！");
        }

        boolean stockNeedsSync = "0".equals(old.getStatus()) && !isCompletingOrCancelling && old.getOutId() != null;

        if (stockNeedsSync)
        {
            // 合并新旧值（前端可能只传部分字段）
            Long newPaperGoodsId = eduPrintRecord.getPaperGoodsId() != null ? eduPrintRecord.getPaperGoodsId() : old.getPaperGoodsId();
            Long newPrintCount = eduPrintRecord.getPrintCount() != null ? eduPrintRecord.getPrintCount() : old.getPrintCount();
            Long newPageCount = eduPrintRecord.getPageCount() != null ? eduPrintRecord.getPageCount() : old.getPageCount();
            String newPrintSide = StringUtils.isNotEmpty(eduPrintRecord.getPrintSide()) ? eduPrintRecord.getPrintSide() : old.getPrintSide();

            // 校验与重新计算耗纸量（按该记录已保存的 templatePaperCount 与 previewPaperCount 重新计算）
            if (newPageCount == null || newPageCount <= 0)
            {
                newPageCount = 1L;
            }
            if (newPrintCount == null || newPrintCount <= 0)
            {
                throw new ServiceException("印刷份数必须大于0！");
            }
            if (StringUtils.isEmpty(newPrintSide))
            {
                newPrintSide = "1";
            }
            // 双页印刷按 (newPageCount + 1) / 2 向上取整计算每份实际用纸张数
            long sheetsPerCopy = "2".equals(newPrintSide) ? ((newPageCount + 1) / 2) : newPageCount;
            long formalSheets = newPrintCount * sheetsPerCopy;
            long newTotalSheets = formalSheets + savedExtraSheets;

            // 对比是否有库存相关字段变化
            long oldTotalSheets = old.getTotalPages() != null ? old.getTotalPages() : 0L;
            boolean paperChanged = !java.util.Objects.equals(newPaperGoodsId, old.getPaperGoodsId());
            boolean sheetsChanged = newTotalSheets != oldTotalSheets;

            if (paperChanged || sheetsChanged)
            {
                // 1. 作废旧出库单，库存自动回退（若后续校验失败触发事务回滚，此回退也会一并撤销）
                stockOutService.cancelEduStockOut(old.getOutId());

                // 2. 校验新库存（旧出库已作废，当前库存已包含回退量）
                StockGoods paperGoods = stockGoodsMapper.selectEduGoodsByGoodsId(newPaperGoodsId);
                if (paperGoods == null)
                {
                    throw new ServiceException("选中的用纸物品不存在！");
                }
                long currentStock = paperGoods.getStockNum() == null ? 0L : paperGoods.getStockNum();
                long conversionRate = paperGoods.getConversionRate() != null && paperGoods.getConversionRate() > 0 ? paperGoods.getConversionRate() : 1L;
                long remainSheets = paperGoods.getRemainSheets() == null ? 0L : paperGoods.getRemainSheets();
                long totalStockNum = currentStock * conversionRate + remainSheets;
                String sideDesc = "2".equals(newPrintSide) ? "双页印刷" : "单页印刷";
                String extraDesc = savedExtraSheets > 0
                        ? (" + 模板" + savedTemplatePaper + "张 + 预览" + savedPreviewPaper + "张")
                        : " [旧规则，未计入额外用纸]";
                if (totalStockNum < newTotalSheets)
                {
                    throw new ServiceException("用纸【" + paperGoods.getGoodsName() + "】库存不足，当前库存为 " + totalStockNum
                            + " 张，本次印刷总耗纸需求为 " + newTotalSheets + " 张（" + newPrintCount + "份 × 每份" + newPageCount + "页[" + sideDesc + "，耗纸" + sheetsPerCopy + "张/份] = " + formalSheets + "张" + extraDesc + "）！");
                }

                // 3. 创建新出库单扣减库存
                String effectiveTeacherName = "";
                if (hasValidTeacherId(effectiveTeacherId))
                {
                    if (java.util.Objects.equals(effectiveTeacherId, old.getTeacherId()) && StringUtils.isNotEmpty(old.getTeacherName()))
                    {
                        effectiveTeacherName = old.getTeacherName();
                    }
                    else if (eduTeacherMapper != null)
                    {
                        EduTeacher t = eduTeacherMapper.selectEduTeacherByTeacherId(effectiveTeacherId);
                        if (t != null && StringUtils.isNotEmpty(t.getTeacherName()))
                        {
                            effectiveTeacherName = t.getTeacherName();
                        }
                    }
                    if (StringUtils.isEmpty(effectiveTeacherName) && StringUtils.isNotEmpty(eduPrintRecord.getTeacherName()))
                    {
                        effectiveTeacherName = eduPrintRecord.getTeacherName().trim();
                    }
                }
                String receiver = resolveApplicantReceiver(effectiveTeacherName, effectiveStudentName);
                String op = StringUtils.isNotEmpty(eduPrintRecord.getOperator()) ? eduPrintRecord.getOperator() : old.getOperator();

                StockOut stockOut = new StockOut();
                stockOut.setOutType("3");
                stockOut.setReceiver(receiver);
                stockOut.setOperator(op);
                stockOut.setOutTime(eduPrintRecord.getPrintTime() != null ? eduPrintRecord.getPrintTime() : old.getPrintTime());
                stockOut.setRemark("关联印刷登记【" + (StringUtils.isNotEmpty(eduPrintRecord.getPrintName()) ? eduPrintRecord.getPrintName() : old.getPrintName())
                        + "】用纸出库(修改后 " + newPrintCount + "份 × 每份" + newPageCount + "页[" + sideDesc + "] = " + formalSheets + "张" + extraDesc + " = " + newTotalSheets + "张)");

                List<StockOutItem> items = new ArrayList<>();
                StockOutItem item = new StockOutItem();
                item.setGoodsId(newPaperGoodsId);
                item.setQuantity(newTotalSheets);
                items.add(item);
                stockOut.setItemList(items);
                stockOutService.insertEduStockOut(stockOut);

                // 4. 回写新出库单ID和新耗纸量
                eduPrintRecord.setOutId(stockOut.getOutId());
                eduPrintRecord.setTotalPages(newTotalSheets);
                eduPrintRecord.setPaperGoodsId(newPaperGoodsId);
                eduPrintRecord.setPrintCount(newPrintCount);
                eduPrintRecord.setPageCount(newPageCount);
                eduPrintRecord.setPrintSide(newPrintSide);
            }
            else
            {
                eduPrintRecord.setTotalPages(newTotalSheets);
            }
        }

        eduPrintRecord.setUpdateTime(DateUtils.getNowDate());
        if (eduPrintRecord.getAttachment() != null)
        {
            eduPrintRecord.setAttachment(normalizeAttachmentForStorage(eduPrintRecord.getAttachment()));
        }
        if (eduPrintRecord.getClassId() != null && eduPrintRecord.getClassId() > 0 && eduClassMapper != null && StringUtils.isEmpty(eduPrintRecord.getClassName()))
        {
            EduClass ec = eduClassMapper.selectEduClassByClassId(eduPrintRecord.getClassId());
            if (ec != null)
            {
                eduPrintRecord.setClassName(ec.getClassName());
                if (StringUtils.isEmpty(eduPrintRecord.getGrade()) && StringUtils.isNotEmpty(ec.getGrade()))
                {
                    eduPrintRecord.setGrade(ec.getGrade());
                }
            }
        }
        return eduPrintRecordMapper.updateEduPrintRecord(eduPrintRecord);
    }

    /**
     * 作废单条印刷登记（同步作废关联耗材出库单并回退纸张库存）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>根据 {@code printId} 查询印刷登记记录，校验记录存在且当前未处于 {@code "2"}（已作废）状态；</li>
     *   <li>调用 {@link #isHistoricalBaselinePrintRecord(EduPrintRecord)} 校验该单据是否属于 2026-10-14 盘点锁定的历史基准数据，命中则拒绝日常作废；</li>
     *   <li>若存在关联出库单 {@code outId}，调用 {@link IStockOutService#cancelEduStockOut(Long)} 作废出库单并自动回退对应纸张库存；</li>
     *   <li>构造精简更新实体将状态置为 {@code "2"}（已作废）、刷新 {@code updateTime} 并写入数据库。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验说明：
     * <ul>
     *   <li>事务：标注 {@code @Transactional(rollbackFor = Exception.class)}，确保出库单退库与文印单状态置为作废原子执行；</li>
     *   <li>权限校验：本层无注解，由上游 {@code EduPrintRecordController#cancel} 的 {@code @PreAuthorize("@ss.hasPermi('edu:record:edit')")} 校验；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>异常触发：记录不存在、已处于作废态（防重复回退库存导致账面虚增）、或属于历史基准锁定数据时抛出 {@link ServiceException}；</li>
     *   <li>无关联出库单：若 {@code outId == null}（历史早期数据），跳过出库退库步骤直接置为作废。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController#cancel(Long)}（{@code PUT /edu/record/cancel/{printId}}）、{@code EduPrintExtraPaperAndWechatImportTest}；</li>
     *   <li>内部依赖：{@link #isHistoricalBaselinePrintRecord(EduPrintRecord)}；</li>
     *   <li>下游交互：{@code EduPrintRecordMapper#selectEduPrintRecordByPrintId} / {@code updateEduPrintRecord} + {@code ISysConfigService#selectConfigByKey} + {@code IStockOutService#cancelEduStockOut} → 读写 {@code edu_print_record}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}、{@code sys_config}；</li>
     *   <li>返回流向：返回更新受影响行数（正常为 {@code 1}）至控制器封装为 {@code AjaxResult} 响应前端。</li>
     * </ul>
     * 
     * @param printId 印刷登记主键（对应 {@code edu_print_record.print_id}）
     * @return 更新受影响行数（正常为 {@code 1}）；不满足前置条件时抛出 {@link ServiceException}
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int cancelEduPrintRecord(Long printId)
    {
        EduPrintRecord record = eduPrintRecordMapper.selectEduPrintRecordByPrintId(printId);
        if (record == null)
        {
            throw new ServiceException("印刷登记记录不存在！");
        }
        if ("2".equals(record.getStatus()))
        {
            throw new ServiceException("该印刷登记已作废，请勿重复操作！");
        }
        if (isHistoricalBaselinePrintRecord(record))
        {
            throw new ServiceException("该印刷登记属于2026-10-14历史基准数据，实物库存已重新盘点锁定，禁止通过日常接口作废！如需调整请走专项运维核查流程。");
        }

        // 同步作废关联的出库单，库存自动回退
        if (record.getOutId() != null)
        {
            stockOutService.cancelEduStockOut(record.getOutId());
        }

        EduPrintRecord updateObj = new EduPrintRecord();
        updateObj.setPrintId(printId);
        updateObj.setStatus("2"); // 2-已作废
        updateObj.setUpdateTime(DateUtils.getNowDate());
        return eduPrintRecordMapper.updateEduPrintRecord(updateObj);
    }

    /**
     * 批量完成印刷登记（将选中记录标记为已完成，不改动库存）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>若 {@code printIds} 非空，在事务内逐个遍历主键并查询原记录；</li>
     *   <li>自动跳过不存在或已作废（{@code status = "2"}）的记录（避免已作废单据被误转为已完成）；</li>
     *   <li>对其余有效记录构造仅含主键、状态 {@code "1"}（已完成）及 {@code updateTime} 的更新对象执行更新，累加成功条数并返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验说明：
     * <ul>
     *   <li>事务：标注 {@code @Transactional(rollbackFor = Exception.class)}；</li>
     *   <li>权限校验：本层无注解，由上游 {@code EduPrintRecordController#completeBatch} 的 {@code @PreAuthorize("@ss.hasPermi('edu:record:edit')")} 校验；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>空值与全部跳过：{@code printIds} 为 {@code null}、空数组或全部命中“不存在/已作废”时返回 {@code 0}，不抛出异常；</li>
     *   <li>不改动库存：批量完工仅改变单据状态，不会触发出库单及库存重新计算。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController#completeBatch(Long[])}（{@code PUT /edu/record/complete/batch}）；</li>
     *   <li>内部依赖：无额外私有辅助方法调用；</li>
     *   <li>下游交互：{@code EduPrintRecordMapper#selectEduPrintRecordByPrintId} / {@code updateEduPrintRecord} → 读写 {@code edu_print_record}；</li>
     *   <li>返回流向：返回实际更新成功的记录条数至控制器 {@code toAjax} 返回前端提示批量完工结果。</li>
     * </ul>
     * 
     * @param printIds 需要完成的印刷登记主键集合（可为 {@code null} 或空数组）
     * @return 实际完成状态更新的记录条数
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int completeEduPrintRecordByPrintIds(Long[] printIds)
    {
        int count = 0;
        if (printIds != null)
        {
            for (Long printId : printIds)
            {
                EduPrintRecord record = eduPrintRecordMapper.selectEduPrintRecordByPrintId(printId);
                if (record == null || "2".equals(record.getStatus()))
                {
                    // 不存在或已作废的记录跳过
                    continue;
                }
                EduPrintRecord updateObj = new EduPrintRecord();
                updateObj.setPrintId(printId);
                updateObj.setStatus("1"); // 1-已完成
                updateObj.setUpdateTime(DateUtils.getNowDate());
                count += eduPrintRecordMapper.updateEduPrintRecord(updateObj);
            }
        }
        return count;
    }

    /**
     * 批量作废印刷登记（同步作废关联耗材出库单并回退库存）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>若 {@code printIds} 非空，在统一事务内遍历各主键并查询原记录；</li>
     *   <li>跳过不存在或已作废（{@code status = "2"}）的记录（保证幂等容错，不因个别已作废记录阻断整批）；</li>
     *   <li>对有效记录若存在 {@code outId}，先调用 {@link IStockOutService#cancelEduStockOut(Long)} 作废关联出库单回退库存，再将文印记录置为 {@code "2"}（已作废）并累加计数。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验说明：
     * <ul>
     *   <li>事务：标注 {@code @Transactional(rollbackFor = Exception.class)}，任一条联动出库作废抛出异常均会触发整批回滚；</li>
     *   <li>权限校验：本层无注解，由上游 {@code EduPrintRecordController#cancelBatch} 的 {@code @PreAuthorize("@ss.hasPermi('edu:record:edit')")} 校验；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>空值与部分无效：{@code printIds} 为 {@code null} 或无有效记录时返回 {@code 0}；</li>
     *   <li>注意差异：单条 {@link #cancelEduPrintRecord(Long)} 会对已作废记录抛异常且检查历史基准锁定；本批量方法对已作废记录静默跳过，联动退库时的基准锁定仍由下游 {@code stockOutService.cancelEduStockOut} 兜底拦截。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController#cancelBatch(Long[])}（{@code PUT /edu/record/cancel/batch}）；</li>
     *   <li>内部依赖：无额外私有辅助方法调用；</li>
     *   <li>下游交互：{@code EduPrintRecordMapper#selectEduPrintRecordByPrintId} / {@code updateEduPrintRecord} + {@code IStockOutService#cancelEduStockOut} → 读写 {@code edu_print_record}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}；</li>
     *   <li>返回流向：返回实际作废条数至控制器 {@code toAjax} 返回前端刷新台账。</li>
     * </ul>
     * 
     * @param printIds 需要作废的印刷登记主键集合（可为 {@code null} 或空数组）
     * @return 实际作废成功的记录条数
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int cancelEduPrintRecordByPrintIds(Long[] printIds)
    {
        int count = 0;
        if (printIds != null)
        {
            for (Long printId : printIds)
            {
                EduPrintRecord record = eduPrintRecordMapper.selectEduPrintRecordByPrintId(printId);
                if (record == null || "2".equals(record.getStatus()))
                {
                    // 不存在或已作废的记录跳过
                    continue;
                }
                if (record.getOutId() != null)
                {
                    stockOutService.cancelEduStockOut(record.getOutId());
                }
                EduPrintRecord updateObj = new EduPrintRecord();
                updateObj.setPrintId(printId);
                updateObj.setStatus("2"); // 2-已作废
                updateObj.setUpdateTime(DateUtils.getNowDate());
                count += eduPrintRecordMapper.updateEduPrintRecord(updateObj);
            }
        }
        return count;
    }

    /**
     * 记录印刷错误损耗（创建错误损耗出库单扣减库存，并回写 {@code error_count} / {@code error_out_id}）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>根据 {@code printId} 查询原记录 {@code old}，校验记录存在且未处于 {@code "2"}（已作废）状态；</li>
     *   <li>校验本次申报的错误损耗张数 {@code errorCount} 非空且大于 {@code 0}；</li>
     *   <li>若原记录此前已产生错误损耗出库单（{@code errorOutId != null}），先尝试调用 {@link IStockOutService#cancelEduStockOut(Long)} 作废旧错误出库单以回退库存，允许工作人员多次修正错误张数；</li>
     *   <li>按原单相同的 {@code paperGoodsId} 查询纸张当前库存，核对 {@code 整箱数 × 换算率 + 散张余量 >= errorCount}；</li>
     *   <li>创建一条 {@code outType = "3"}（耗材出库）的错误损耗出库单扣减对应纸张张数，并将 {@code errorCount}、{@code errorRemark} 及新生成的 {@code errorOutId} 回写至 {@code edu_print_record}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验说明：
     * <ul>
     *   <li>事务：标注 {@code @Transactional(rollbackFor = Exception.class)}，保障旧错误出库单退库、新错误出库单扣库存与文印主表回写的原子性；</li>
     *   <li>权限校验：本层无注解，由上游 {@code EduPrintRecordController#recordPrintError} 的 {@code @PreAuthorize("@ss.hasPermi('edu:record:edit')")} 校验；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>异常触发：单据不存在、已作废、{@code errorCount <= 0}、关联纸张物品不存在或库存不足以扣减 {@code errorCount} 时抛出 {@link ServiceException} 并回滚事务；</li>
     *   <li>已作废旧单容错：若此前 {@code errorOutId} 已被管理员在出库模块手动提前作废，捕获 {@code cancelEduStockOut} 抛出的异常后忽略并继续按新错误张数扣库；</li>
     *   <li>空备注兼容：{@code errorRemark} 为空时规范化为空串，避免拼接出库单备注出现 {@code null}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController#recordPrintError(EduPrintRecord)}（{@code PUT /edu/record/recordPrintError}）；</li>
     *   <li>内部依赖：{@link #resolveApplicantReceiver(String, String)}；</li>
     *   <li>下游交互：{@code EduPrintRecordMapper#selectEduPrintRecordByPrintId} / {@code updateEduPrintRecord} + {@code StockGoodsMapper#selectEduGoodsByGoodsId} + {@code IStockOutService#cancelEduStockOut} / {@code insertEduStockOut} → 读写 {@code edu_print_record}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}；</li>
     *   <li>返回流向：返回更新受影响行数（正常为 {@code 1}）至控制器 {@code toAjax} 返回前端刷新单据错误损耗张数。</li>
     * </ul>
     *
     * @param eduPrintRecord 包含 {@code printId}（必传）、{@code errorCount}（必传且 {@code > 0}）、{@code errorRemark}（可选）与 {@code operator}（可选）的实体对象
     * @return 更新受影响行数（正常为 {@code 1}）；校验不通过或库存不足时抛出 {@link ServiceException}
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int recordPrintError(EduPrintRecord eduPrintRecord)
    {
        EduPrintRecord old = eduPrintRecordMapper.selectEduPrintRecordByPrintId(eduPrintRecord.getPrintId());
        if (old == null)
        {
            throw new ServiceException("印刷登记记录不存在！");
        }
        if ("2".equals(old.getStatus()))
        {
            throw new ServiceException("该印刷登记已作废，不能记录印刷错误！");
        }

        Long errorCount = eduPrintRecord.getErrorCount();
        if (errorCount == null || errorCount <= 0)
        {
            throw new ServiceException("印刷错误张数必须大于0！");
        }

        // 若已有错误出库单，先作废回退库存（允许多次修正错误数量）
        if (old.getErrorOutId() != null)
        {
            try
            {
                stockOutService.cancelEduStockOut(old.getErrorOutId());
            }
            catch (Exception e)
            {
                // 忽略已作废的情况（例如出库单已在仓储端单独作废），避免阻塞后续重新生成正确的错误出库单
            }
        }

        // 校验库存（用同一纸张类型，错误张数单独扣减）
        Long paperGoodsId = old.getPaperGoodsId();
        StockGoods paperGoods = stockGoodsMapper.selectEduGoodsByGoodsId(paperGoodsId);
        if (paperGoods == null)
        {
            throw new ServiceException("关联的用纸物品不存在！");
        }
        long currentStock = paperGoods.getStockNum() == null ? 0L : paperGoods.getStockNum();
        long conversionRate = paperGoods.getConversionRate() == null ? 0L : paperGoods.getConversionRate();
        long remainSheets = paperGoods.getRemainSheets() == null ? 0L : paperGoods.getRemainSheets();
        long totalStockNum = currentStock * conversionRate + remainSheets;
        if (totalStockNum < errorCount)
        {
            throw new ServiceException("用纸【" + paperGoods.getGoodsName() + "】库存不足，当前库存为 " + totalStockNum
                    + " 张，本次印刷错误需扣减 " + errorCount + " 张！");
        }

        // 创建错误出库单
        String receiver = resolveApplicantReceiver(old.getTeacherName(), old.getStudentName());
        String op = StringUtils.isNotEmpty(eduPrintRecord.getOperator()) ? eduPrintRecord.getOperator() : old.getOperator();
        String errorRemark = StringUtils.isNotEmpty(eduPrintRecord.getErrorRemark()) ? eduPrintRecord.getErrorRemark() : "";

        StockOut stockOut = new StockOut();
        stockOut.setOutType("3");
        stockOut.setReceiver(receiver);
        stockOut.setOperator(op);
        stockOut.setOutTime(DateUtils.getNowDate());
        stockOut.setRemark("关联印刷登记【" + old.getPrintName() + "】印刷错误损耗 " + errorCount + " 张"
                + (StringUtils.isNotEmpty(errorRemark) ? "，原因：" + errorRemark : ""));

        List<StockOutItem> items = new ArrayList<>();
        StockOutItem item = new StockOutItem();
        item.setGoodsId(paperGoodsId);
        item.setQuantity(errorCount);
        items.add(item);
        stockOut.setItemList(items);
        stockOutService.insertEduStockOut(stockOut);

        // 回写错误统计字段
        EduPrintRecord updateObj = new EduPrintRecord();
        updateObj.setPrintId(eduPrintRecord.getPrintId());
        updateObj.setErrorCount(errorCount);
        updateObj.setErrorRemark(errorRemark);
        updateObj.setErrorOutId(stockOut.getOutId());
        updateObj.setUpdateTime(DateUtils.getNowDate());
        return eduPrintRecordMapper.updateEduPrintRecord(updateObj);
    }

    /**
     * 批量删除印刷登记（逐条级联删除关联出库单并自动回退库存）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>判断 {@code printIds} 非空且长度大于 {@code 0}；</li>
     *   <li>在统一事务内循环调用 {@link #deleteEduPrintRecordByPrintId(Long)}，逐条执行历史基准校验、关联出库单级联退库删除以及文印记录逻辑删除；</li>
     *   <li>全部成功后返回传入数组长度（为空时返回 {@code 0}）。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验说明：
     * <ul>
     *   <li>事务：标注 {@code @Transactional(rollbackFor = Exception.class)}，任一条删除或联动作废退库异常均导致整批回滚；</li>
     *   <li>权限校验：本层无注解，由上游 {@code EduPrintRecordController#remove} 的 {@code @PreAuthorize("@ss.hasPermi('edu:record:remove')")} 校验；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>{@code printIds} 为 {@code null} 或长度为 {@code 0} 时直接返回 {@code 0}；</li>
     *   <li>未直接调用 Mapper 批量删除 SQL，而是逐条委托 {@link #deleteEduPrintRecordByPrintId}，确保每一单都能联动回退关联出库单库存并校验历史基准锁定。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController#remove(Long[])}（{@code DELETE /edu/record/{printIds}}）；</li>
     *   <li>内部依赖：循环调用本类 {@link #deleteEduPrintRecordByPrintId(Long)}；</li>
     *   <li>下游交互：间接操作 {@code edu_print_record}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}、{@code sys_config}；</li>
     *   <li>返回流向：返回删除数量至控制器 {@code toAjax} 返回前端操作提示。</li>
     * </ul>
     * 
     * @param printIds 需要删除的印刷登记主键数组（可为 {@code null} 或空数组）
     * @return 成功提交时返回传入数组长度；数组为空时返回 {@code 0}
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteEduPrintRecordByPrintIds(Long[] printIds)
    {
        if (printIds != null && printIds.length > 0)
        {
            for (Long printId : printIds)
            {
                deleteEduPrintRecordByPrintId(printId);
            }
            return printIds.length;
        }
        return 0;
    }

    /**
     * 删除单条印刷登记信息（逻辑删除，并级联删除关联出库单及自动回退库存）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>根据 {@code printId} 查询原记录，若记录存在且通过 {@link #isHistoricalBaselinePrintRecord(EduPrintRecord)} 判定属于历史盘点基准锁定区间，则抛出 {@link ServiceException} 禁止删除；</li>
     *   <li>若记录存在且关联了 {@code outId}，调用 {@link IStockOutService#deleteEduStockOutByOutId(Long)} 级联处理出库单（若出库单尚未作废则先作废回退纸张库存，再逻辑置删）；</li>
     *   <li>调用 {@link EduPrintRecordMapper#deleteEduPrintRecordByPrintId(Long)} 将 {@code edu_print_record.del_flag} 置为 {@code '2'}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验说明：
     * <ul>
     *   <li>事务：标注 {@code @Transactional(rollbackFor = Exception.class)}，出库级联退库与文印置删同事务提交或回滚；</li>
     *   <li>权限校验：本层无注解，经 {@link #deleteEduPrintRecordByPrintIds} 间接由 {@code EduPrintRecordController#remove} 控制；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>历史基准锁定：命中基准 ID 区间时抛出 {@link ServiceException}；</li>
     *   <li>联动出库异常：捕获 {@code stockOutService.deleteEduStockOutByOutId} 异常并包装为可读 {@link ServiceException} 触发回滚；</li>
     *   <li>记录不存在：若 {@code record == null}，跳过保护与出库联动直接调用 Mapper 返回 {@code 0}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #deleteEduPrintRecordByPrintIds(Long[])}（{@code DELETE /edu/record/{printIds}}）、{@code EduPrintExtraPaperAndWechatImportTest}；</li>
     *   <li>内部依赖：{@link #isHistoricalBaselinePrintRecord(EduPrintRecord)}；</li>
     *   <li>下游交互：{@code EduPrintRecordMapper#selectEduPrintRecordByPrintId} / {@code deleteEduPrintRecordByPrintId} + {@code ISysConfigService#selectConfigByKey} + {@code IStockOutService#deleteEduStockOutByOutId} → 读写 {@code edu_print_record}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}、{@code sys_config}；</li>
     *   <li>返回流向：返回逻辑删除受影响行数给调用方或批量删除循环。</li>
     * </ul>
     * 
     * @param printId 印刷登记主键（对应 {@code edu_print_record.print_id}）
     * @return 删除受影响行数（命中记录为 {@code 1}，未命中为 {@code 0}）；命中历史基准或联动异常时抛出 {@link ServiceException}
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteEduPrintRecordByPrintId(Long printId)
    {
        EduPrintRecord record = eduPrintRecordMapper.selectEduPrintRecordByPrintId(printId);
        if (record != null && isHistoricalBaselinePrintRecord(record))
        {
            throw new ServiceException("该印刷登记【" + record.getPrintName() + "】属于历史基准锁定数据，禁止直接删除！");
        }
        if (record != null && record.getOutId() != null)
        {
            try
            {
                // 级联处理关联出库单（若未作废自动先作废回退库存，并置为删除）
                stockOutService.deleteEduStockOutByOutId(record.getOutId());
            }
            catch (Exception e)
            {
                throw new ServiceException("删除印刷登记失败，关联出库单联动处理异常: " + e.getMessage());
            }
        }
        return eduPrintRecordMapper.deleteEduPrintRecordByPrintId(printId);
    }

    /**
     * 判断印刷登记记录是否属于盘点基准锁定范围内的历史文印数据
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>若 {@code record} 或其 {@code printId} 为 {@code null}，直接返回 {@code false}；</li>
     *   <li>设定默认历史基准最大主键阈值 {@code 1110L}；若系统配置服务 {@code configService} 可用，读取键 {@code edu.stock.baseline.maxPrintId} 并解析覆盖默认值；</li>
     *   <li>比较 {@code record.getPrintId() <= maxPrintId}，满足则判定为已盘点锁定的历史基准数据。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验说明：无独立事务、权限及参数校验注解；随上层写事务运行。
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>当 {@code configService} 未注入（如离线单元测试）或系统参数值非合法整数时，捕获异常静默回退默认阈值 {@code 1110L}，保证基准保护不会因配置脏数据失效。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #cancelEduPrintRecord(Long)}、{@link #deleteEduPrintRecordByPrintId(Long)}；</li>
     *   <li>内部依赖：{@link StringUtils#isNotEmpty(String)}；</li>
     *   <li>下游交互：{@code ISysConfigService#selectConfigByKey("edu.stock.baseline.maxPrintId")} → 读取 {@code sys_config}（含 Redis 缓存）；</li>
     *   <li>返回流向：返回布尔值给作废/删除方法决定是否阻断日常操作。</li>
     * </ul>
     *
     * @param record 待核查的印刷登记实体
     * @return 若主键落入历史盘点基准锁定区间（{@code <= maxPrintId}）返回 {@code true}，否则返回 {@code false}
     */
    private boolean isHistoricalBaselinePrintRecord(EduPrintRecord record)
    {
        if (record == null || record.getPrintId() == null)
        {
            return false;
        }
        // 默认以 2026-10-14 盘点锁定的最大主键 1110 作为只读保护红线，支持运维通过系统参数动态调整
        Long maxPrintId = 1110L;
        if (configService != null)
        {
            String val = configService.selectConfigByKey("edu.stock.baseline.maxPrintId");
            if (StringUtils.isNotEmpty(val))
            {
                try
                {
                    maxPrintId = Long.parseLong(val.trim());
                }
                // 配置值格式非数字时静默保留默认阈值 1110L，避免因误配置导致盘点保护失效或报错
                catch (Exception ignored) {}
            }
        }
        return record.getPrintId() <= maxPrintId;
    }

    /**
     * 获取多维度文印统计报表数据
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@link EduPrintRecordMapper#selectPrintSummary(EduPrintRecord)} 获取各状态文印工单数、印刷份数与耗纸总页数；若为空则构造全 0 兜底 Map；</li>
     *   <li>从 {@link ISysConfigService} 读取 {@code edu.print.paperPricePerSheet}（默认 {@code 0.06} 元/张）与 {@code edu.print.sheetsPerReam}（默认 {@code 500.0} 张/令）；</li>
     *   <li>以已完成耗纸页数 {@code completedPages}（缺失时回退 {@code totalPages}）为基准，分别保留 1 位小数估算总令数 {@code totalReams}、保留 2 位小数估算总耗纸金额 {@code totalCost}，合并写入 {@code summary}；</li>
     *   <li>依次查询纸张类型分布（{@code selectPaperTypeStats}）、年级分布（{@code selectGradePrintStats}）、教师文印排行 TOP100（{@code selectTeacherPrintStats}）与近 6 个月月度走势（{@code selectMonthlyPrintStats}），空结果均兜底为空集合并组装至 {@link com.doupi.edu.domain.vo.EduPrintReportVo}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验说明：
     * <ul>
     *   <li>事务：不涉及事务（多条只读聚合查询）；</li>
     *   <li>权限校验：本层无注解，后台报表由 {@code EduPrintRecordController#report} 的 {@code @PreAuthorize("@ss.hasAnyPermi('edu:record:list,edu:report:list')")} 校验；大屏端 {@code DoupiScreenController} 为放行聚合端点；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>空数据集兜底：各子查询返回 {@code null} 时自动补全全 0 汇总 Map 或不可变空列表，确保前端与大屏消费方不发生空指针；</li>
     *   <li>系统参数容错：单价或每令张数未配置、{@code configService} 未注入或数值格式异常时静默使用默认值 {@code 0.06} 与 {@code 500.0}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController#report(EduPrintRecord)}（{@code GET /edu/record/report}）、{@code DoupiScreenController#buildScreenDataMap()}（{@code GET /screen/data} / {@code GET /screen/stream}）；</li>
     *   <li>内部依赖：串联 5 个统计查询与 {@link ISysConfigService#selectConfigByKey(String)}；</li>
     *   <li>下游交互：{@code EduPrintRecordMapper#selectPrintSummary} / {@code selectPaperTypeStats} / {@code selectGradePrintStats} / {@code selectTeacherPrintStats} / {@code selectMonthlyPrintStats} + {@code ISysConfigService#selectConfigByKey} → 聚合查询 {@code edu_print_record}、{@code sys_user}、{@code edu_teacher}、{@code sys_config}；</li>
     *   <li>返回流向：返回 {@link com.doupi.edu.domain.vo.EduPrintReportVo} 至文印报表控制器或校园数据大屏聚合逻辑渲染看板数据。</li>
     * </ul>
     *
     * @param eduPrintRecord 统计筛选条件载体（可按时间区间、状态、纸张型号、年级、教师、学生或印刷名称过滤；月度走势固定统计全校近 6 个月）
     * @return 完整非空的 {@link com.doupi.edu.domain.vo.EduPrintReportVo} 报表视图对象
     */
    @Override
    public com.doupi.edu.domain.vo.EduPrintReportVo getPrintReport(EduPrintRecord eduPrintRecord)
    {
        com.doupi.edu.domain.vo.EduPrintReportVo vo = new com.doupi.edu.domain.vo.EduPrintReportVo();
        
        // 1. 概览汇总
        java.util.Map<String, Object> summary = eduPrintRecordMapper.selectPrintSummary(eduPrintRecord);
        if (summary == null)
        {
            summary = new java.util.HashMap<>();
            summary.put("totalJobs", 0);
            summary.put("totalPrintCount", 0);
            summary.put("totalPages", 0);
            summary.put("completedJobs", 0);
            summary.put("completedPrintCount", 0);
            summary.put("completedPages", 0);
            summary.put("pendingJobs", 0);
            summary.put("pendingPrintCount", 0);
            summary.put("pendingPages", 0);
            summary.put("cancelledJobs", 0);
            summary.put("cancelledPages", 0);
        }
        long totalPages = summary.get("totalPages") != null ? ((Number) summary.get("totalPages")).longValue() : 0L;
        long completedPages = summary.get("completedPages") != null ? ((Number) summary.get("completedPages")).longValue() : totalPages;
        // 纸张单价默认 0.06 元/张、每令默认 500 张，未配置系统参数时按常见校园印刷标准估算成本
        double unitPrice = 0.06;
        double sheetsPerReam = 500.0;
        if (configService != null)
        {
            String priceStr = configService.selectConfigByKey("edu.print.paperPricePerSheet");
            if (StringUtils.isNotEmpty(priceStr))
            {
                // 配置值格式异常时静默保留默认单价 0.06 元/张，防止报表页面整体报错
                try { unitPrice = Double.parseDouble(priceStr); } catch (Exception ignored) {}
            }
            String reamStr = configService.selectConfigByKey("edu.print.sheetsPerReam");
            if (StringUtils.isNotEmpty(reamStr))
            {
                // 配置值格式异常时静默保留默认每令 500 张，防止后续除法异常或页面崩溃
                try { sheetsPerReam = Double.parseDouble(reamStr); } catch (Exception ignored) {}
            }
        }
        // 令数保留 1 位小数（×10 四舍五入再除 10），金额保留 2 位小数（×100 四舍五入再除 100）
        double reams = Math.round((completedPages / sheetsPerReam) * 10.0) / 10.0;
        double totalCost = Math.round(completedPages * unitPrice * 100.0) / 100.0;
        summary.put("unitPrice", unitPrice);
        summary.put("sheetsPerReam", sheetsPerReam);
        summary.put("totalReams", reams);
        summary.put("totalCost", totalCost);
        vo.setSummary(summary);

        // 2. 纸张类型分布
        java.util.List<java.util.Map<String, Object>> paperStats = eduPrintRecordMapper.selectPaperTypeStats(eduPrintRecord);
        vo.setPaperTypeStats(paperStats != null ? paperStats : java.util.Collections.emptyList());

        // 3. 各年级文印分布
        java.util.List<java.util.Map<String, Object>> gradeStats = eduPrintRecordMapper.selectGradePrintStats(eduPrintRecord);
        vo.setGradeStats(gradeStats != null ? gradeStats : java.util.Collections.emptyList());

        // 4. 教师文印排行
        java.util.List<java.util.Map<String, Object>> teacherStats = eduPrintRecordMapper.selectTeacherPrintStats(eduPrintRecord);
        vo.setTeacherStats(teacherStats != null ? teacherStats : java.util.Collections.emptyList());

        // 5. 月度走势
        java.util.List<java.util.Map<String, Object>> monthly = eduPrintRecordMapper.selectMonthlyPrintStats();
        vo.setMonthlyTrends(monthly != null ? monthly : java.util.Collections.emptyList());

        return vo;
    }

    /**
     * 规范化入库附件地址
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>若 {@code rawAttachment} 为 {@code null} 或空串，原样返回；去除首尾空格后为空则返回 {@code ""}；</li>
     *   <li>识别历史 HTTP 域名（{@code http://doupi.cloud/profile/}、{@code http://www.doupi.cloud/profile/}）或旧服务器裸 IP（{@code 101.43.58.160}）前缀的本站附件路径，统一重写为标准 HTTPS 地址 {@code https://doupi.cloud/profile/...}；</li>
     *   <li>已符合 {@code http://}、{@code https://} 或站内相对路径 {@code /profile/} 的地址直接保留；</li>
     *   <li>其余非 URL 相对路径（如微信本地导出目录下的 {@code files/file_...}）统一丢弃返回 {@code ""}，防止无法通过 Web 访问的本地路径污染数据库。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验说明：纯无状态静态工具方法，不涉及事务、权限或注解校验。
     * <p>
     * 边界情况与异常处理：对 {@code null}、全空格串及大小写混合协议头均安全处理，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #doInsertEduPrintRecord(EduPrintRecord, java.util.Set)}、{@link #updateEduPrintRecord(EduPrintRecord)}；</li>
     *   <li>内部依赖：{@link StringUtils#isEmpty(String)}；</li>
     *   <li>下游交互：无数据库与外部接口调用；</li>
     *   <li>返回流向：返回规范化后的附件存储 URL 写入 {@code eduPrintRecord.attachment} 后持久化。</li>
     * </ul>
     *
     * @param rawAttachment 前端或微信导入解析传入的原始附件路径字符串
     * @return 规范化后的可访问附件路径（本地不可访问相对路径被清洗为空串 {@code ""}）
     */
    private static String normalizeAttachmentForStorage(String rawAttachment)
    {
        if (StringUtils.isEmpty(rawAttachment))
        {
            return rawAttachment;
        }
        String trimmed = rawAttachment.trim();
        if (trimmed.isEmpty())
        {
            return "";
        }
        String lower = trimmed.toLowerCase();
        // 统一将历史明文 HTTP 或旧公网 IP 附件地址收敛到正式 HTTPS 域名，确保小程序与后台 HTTPS 环境下可正常预览下载
        if (lower.startsWith("http://doupi.cloud/profile/")
                || lower.startsWith("http://www.doupi.cloud/profile/")
                || lower.startsWith("http://101.43.58.160/profile/")
                || lower.startsWith("https://101.43.58.160/profile/"))
        {
            int profileIdx = lower.indexOf("/profile/");
            return "https://doupi.cloud" + trimmed.substring(profileIdx);
        }
        if (lower.startsWith("http://") || lower.startsWith("https://") || trimmed.startsWith("/profile/"))
        {
            return trimmed;
        }
        // 非 URL 的相对路径（如 files/file_...）不可对外访问，禁止写入附件字段
        return "";
    }

    /**
     * 判断教师主键 ID 是否为有效正整数
     * <p>
     * 核心业务逻辑步骤：判断 {@code teacherId != null && teacherId > 0L}，用于将前端传入的 {@code 0}、负数或 {@code null} 统一视为未选择教师。
     * <p>
     * 事务 / 权限 / 校验说明：无状态静态辅助方法，无事务及校验注解。
     * <p>
     * 边界情况与异常处理：{@code teacherId} 为 {@code null} 或 {@code <= 0L} 时安全返回 {@code false}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #doInsertEduPrintRecord(EduPrintRecord, java.util.Set)}、{@link #updateEduPrintRecord(EduPrintRecord)}；</li>
     *   <li>内部依赖与下游交互：无；</li>
     *   <li>返回流向：返回布尔判断结果用于校验“教师/学生至少填一项”及决定是否反查教师档案。</li>
     * </ul>
     *
     * @param teacherId 待判断的教师 ID
     * @return 当且仅当 {@code teacherId} 非空且大于 {@code 0} 时返回 {@code true}
     */
    private static boolean hasValidTeacherId(Long teacherId)
    {
        return teacherId != null && teacherId > 0L;
    }

    /**
     * 规范化并校验申请学生姓名
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>若入参为 {@code null}，直接返回 {@code null}（用于更新场景区分“未传该字段”与“清空该字段”）；</li>
     *   <li>去除首尾空白后校验字符长度不超过 {@code 100}，超限则抛出 {@link ServiceException}，否则返回去空白后的字符串。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验说明：无状态静态校验工具方法，异常时阻断外层写事务。
     * <p>
     * 边界情况与异常处理：传入 {@code null} 返回 {@code null}；全空白字符串返回 {@code ""}；长度 {@code > 100} 抛出 {@link ServiceException}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #doInsertEduPrintRecord(EduPrintRecord, java.util.Set)}、{@link #updateEduPrintRecord(EduPrintRecord)}；</li>
     *   <li>内部依赖与下游交互：无；</li>
     *   <li>返回流向：返回 {@code null} 或去空白后的学生姓名字符串，回写至 {@code eduPrintRecord.studentName} 并用于领用人生成。</li>
     * </ul>
     *
     * @param rawStudentName 原始申请学生姓名（可为 {@code null}）
     * @return {@code null} 或去除首尾空格且长度不超过 100 的学生姓名
     */
    private static String normalizeStudentName(String rawStudentName)
    {
        if (rawStudentName == null)
        {
            return null;
        }
        String trimmed = rawStudentName.trim();
        if (trimmed.length() > 100)
        {
            throw new ServiceException("申请学生姓名不能超过100个字符！");
        }
        return trimmed;
    }

    /**
     * 解析生成关联耗材出库单的领用人展示标签（受 {@code edu_stock_out.receiver} 50 字符长度限制截断）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>优先取非空 {@code teacherName} 去除首尾空白（超过 50 字符则截断前 50 位）；</li>
     *   <li>若无有效教师姓名且 {@code studentName} 非空，拼接为 {@code "学生：" + studentName.trim()}（超过 50 字符同样截断前 50 位）；</li>
     *   <li>两者均为空时兜底返回 {@code "文印登记"}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验说明：无状态静态辅助方法，无事务及校验注解。
     * <p>
     * 边界情况与异常处理：兼容 {@code null}、纯空格字符串及超长姓名，防止写入 {@code edu_stock_out.receiver} 时触发数据库字段长度溢出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #doInsertEduPrintRecord(EduPrintRecord, java.util.Set)}、{@link #updateEduPrintRecord(EduPrintRecord)}、{@link #recordPrintError(EduPrintRecord)}；</li>
     *   <li>内部依赖：{@link StringUtils#isNotEmpty(String)}；</li>
     *   <li>下游交互：无直接数据库交互，返回值写入 {@code StockOut.receiver} 后随出库单落库至 {@code edu_stock_out}；</li>
     *   <li>返回流向：返回长度不超过 50 的领用人名称字符串。</li>
     * </ul>
     *
     * @param teacherName 申请教师姓名（可为 {@code null} 或空串）
     * @param studentName 申请学生姓名（可为 {@code null} 或空串）
     * @return 规范截断后的出库单领用人名称（永不为 {@code null}，长度 {@code <= 50}）
     */
    private static String resolveApplicantReceiver(String teacherName, String studentName)
    {
        if (StringUtils.isNotEmpty(teacherName) && StringUtils.isNotEmpty(teacherName.trim()))
        {
            String t = teacherName.trim();
            // 适配 edu_stock_out.receiver 列长度上限（50字符），防止教师/学生长名称触发 SQL 截断报错
            return t.length() > 50 ? t.substring(0, 50) : t;
        }
        if (StringUtils.isNotEmpty(studentName) && StringUtils.isNotEmpty(studentName.trim()))
        {
            String label = "学生：" + studentName.trim();
            return label.length() > 50 ? label.substring(0, 50) : label;
        }
        return "文印登记";
    }
}
