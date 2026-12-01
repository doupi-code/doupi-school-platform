package com.doupi.stock.domain;

import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import org.apache.commons.lang3.builder.ToStringBuilder;
import org.apache.commons.lang3.builder.ToStringStyle;
import com.doupi.common.annotation.Excel;
import com.doupi.common.core.domain.BaseEntity;

/**
 * 出库单实体类（对应数据库主表 {@code edu_stock_out}，含跨表联查与明细聚合扩展字段）。
 *
 * <p><b>所属分层：</b>Entity/Domain/DTO/VO（仓储模块 {@code doupi-stock} 核心领域实体，兼作列表查询条件入参、详情/大屏返回视图及 Excel 导出模型）。</p>
 *
 * <p><b>核心职责与业务定位：</b></p>
 * <ul>
 *     <li>承载校园仓储物品出库业务主单据数据，覆盖教师领用、学生领书、印刷用纸/文印耗材领用与损耗出库等核心校园办公及教务场景；</li>
 *     <li>支持单据流水号（{@code CK + yyyyMMdd + 3位流水号}）、出库类型区分（普通整包扣减 vs 文印按“张”拆零扣减）、领用人/班级/部门归属及作废回退状态管理；</li>
 *     <li>通过 MyBatis 联表扩展字段（如 {@code className}、{@code grade}、{@code dept}、{@code printId}、{@code printName}、{@code operatorNickName}）与聚合字段（{@code itemList}、{@code totalQuantity}），减少前端二次请求。</li>
 * </ul>
 *
 * <p><b>依赖核心组件与第三方库：</b></p>
 * <ul>
 *     <li>{@link BaseEntity}：继承平台通用基类，复用 {@code createBy}、{@code createTime}、{@code updateBy}、{@code updateTime}、{@code remark} 及时间区间检索参数 {@code params}（{@code beginTime}/{@code endTime}）；</li>
 *     <li>{@link Excel}：基于 Apache POI 的自定义导出注解，驱动后台管理端出库台账一键导出；</li>
 *     <li>{@link JsonFormat}（Jackson）：约束 {@code outTime} 前后端 JSON 日期序列化/反序列化格式；</li>
 *     <li>{@link ToStringBuilder} / {@link ToStringStyle}（Apache Commons Lang3）：提供多行格式化日志输出能力；</li>
 *     <li>{@link StockOutItem}：一对多关联出库单明细行实体。</li>
 * </ul>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *     <li><b>上游调用方：</b>
 *         <ul>
 *             <li>{@code com.doupi.web.controller.stock.StockOutController}（{@code /stock/out}、{@code /edu/out} 接口参数绑定、列表分页、详情返回、Excel 导出）；</li>
 *             <li>{@code com.doupi.web.controller.screen.DoupiScreenController}（校园数据大屏拉取最新出库动态与统计展示）；</li>
 *             <li>{@code com.doupi.stock.service.IStockOutService} 及其实现类 {@code StockOutServiceImpl}（出库校验、库存扣减、作废退库、基准单据锁定判断）；</li>
 *             <li>{@code com.doupi.edu.service.impl.EduMaterialRecordServiceImpl}（教材发放登记自动生成教师领用/学生领书出库单）；</li>
 *             <li>{@code com.doupi.edu.service.impl.EduPrintRecordServiceImpl}（印刷登记用纸出库、印刷错误损耗出库及级联作废/删除）；</li>
 *             <li>{@code com.doupi.edu.EduPrintExtraPaperAndWechatImportTest}（教务印刷额外用纸与微信导入单元测试校验）。</li>
 *         </ul>
 *     </li>
 *     <li><b>下游依赖与数据交互：</b>
 *         <ul>
 *             <li>内部实体依赖：{@link BaseEntity}、{@link StockOutItem}；</li>
 *             <li>持久层映射：{@code com.doupi.stock.mapper.StockOutMapper}（{@code StockOutMapper.xml}）操作主表 {@code edu_stock_out}，并左联 {@code edu_class}、{@code sys_user}、{@code sys_dept}、{@code edu_print_record} 进行多维信息补全。</li>
 *         </ul>
 *     </li>
 * </ul>
 *
 * @author doupi
 * @date 2026-09-25
 */
public class StockOut extends BaseEntity
{
    // 显式固定序列化版本号，防止后续向实体追加扩展展示字段时引发 Redis 缓存或 RPC 反序列化不兼容
    private static final long serialVersionUID = 1L;

    /**
     * 出库单主键 ID（自增主键）。
     * <p>对应数据库字段：{@code edu_stock_out.out_id}</p>
     * <p>约束说明：由数据库自增生成；系统内历史基准阈值（如 {@code outId <= maxBaselineOutId}，默认 1113）用于保护已盘点锁定的历史单据不被误作废或删除。</p>
     */
    private Long outId;

    /**
     * 出库单号（业务唯一流水编码）。
     * <p>对应数据库字段：{@code edu_stock_out.out_no}</p>
     * <p>生成规则：由 {@code IStockSeqService.generateNo("CK")} 自动生成，格式为 {@code CK + yyyyMMdd + 3位流水号}；支持列表页模糊查询及 Excel 导出。</p>
     */
    @Excel(name = "出库单号")
    private String outNo;

    /**
     * 出库类型（区分领用场景与库存扣减换算口径）。
     * <p>对应数据库字段：{@code edu_stock_out.out_type}</p>
     * <p>字典/枚举值说明：
     * <ul>
     *     <li>{@code "1"}：教师领用（普通整包装扣减）；</li>
     *     <li>{@code "2"}：学生领书（普通整包装扣减，通常关联班级）；</li>
     *     <li>{@code "3"}：印刷用纸/文印耗材出库（当物品 {@code conversionRate > 1} 时，按基础单位“张”执行整包拆零扣减与作废回退）。</li>
     * </ul>
     * </p>
     */
    @Excel(name = "出库类型")
    private String outType;

    /**
     * 领用人或领用班级展示名称。
     * <p>对应数据库字段：{@code edu_stock_out.receiver}</p>
     * <p>业务说明：教师领用时记录教师昵称（并据此在 {@code StockOutMapper.xml} 中匹配 {@code sys_user.nick_name} 关联查询所属部门 {@code dept}）；学生领书时记录班级名称。</p>
     */
    @Excel(name = "领用人/班级")
    private String receiver;

    /**
     * 关联班级 ID（学生领书或班级领用场景下的外键）。
     * <p>对应数据库字段：{@code edu_stock_out.class_id}，关联 {@code edu_class.class_id}</p>
     * <p>约束说明：非班级领用场景可为空。</p>
     */
    @Excel(name = "关联班级ID")
    private Long classId;

    /**
     * 实际出库时间。
     * <p>对应数据库字段：{@code edu_stock_out.out_time}</p>
     * <p>格式与默认值：前端通过 {@code yyyy-MM-dd} 格式交互与导出，列宽设为 30 避免 Excel 日期显示为 {@code ###}；新增时若未传值则由服务端默认填充当前时间。</p>
     */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "出库时间", width = 30, dateFormat = "yyyy-MM-dd")
    private Date outTime;

    /**
     * 经办人名称（历史快照文本）。
     * <p>对应数据库字段：{@code edu_stock_out.operator}</p>
     * <p>赋值策略：新增出库单时若未显式传入，优先取当前登录用户昵称，其次取 {@code createBy}，兜底为 {@code "管理员"}。</p>
     */
    @Excel(name = "经办人")
    private String operator;

    /**
     * 经办人系统用户 ID。
     * <p>对应数据库字段：{@code edu_stock_out.operator_id}，关联 {@code sys_user.user_id}</p>
     * <p>赋值策略：新增时若为空则由 {@code SecurityUtils.getUserId()} 从当前会话自动填充，避免前端伪造操作人。</p>
     */
    private Long operatorId;

    /**
     * 经办人昵称（联表实时查询展示字段，非主表持久化列）。
     * <p>映射来源：{@code StockOutMapper.xml} 通过 {@code left join sys_user op on o.operator_id = op.user_id} 获取 {@code op.nick_name}</p>
     * <p>业务意义：即使用户后续修改了昵称，前端仍可展示最新经办人昵称，同时保留 {@code operator} 字段作为历史快照。</p>
     */
    private String operatorNickName;

    /**
     * 出库单状态。
     * <p>对应数据库字段：{@code edu_stock_out.status}</p>
     * <p>字典/枚举值说明：
     * <ul>
     *     <li>{@code "1"}：正常生效（新增出库单默认写入 {@code "1"}，已完成库存扣减）；</li>
     *     <li>{@code "2"}：已作废（执行作废退库后更新为 {@code "2"}，禁止重复作废）。</li>
     * </ul>
     * </p>
     */
    @Excel(name = "状态")
    private String status;

    /**
     * 逻辑删除标志。
     * <p>对应数据库字段：{@code edu_stock_out.del_flag}</p>
     * <p>字典/枚举值说明：{@code "0"} 代表存在（有效数据，查询默认过滤条件）；{@code "2"} 代表已删除（逻辑删除）。</p>
     */
    private String delFlag;

    /**
     * 关联班级名称（联表查询扩展字段，非 {@code edu_stock_out} 表字段）。
     * <p>映射来源：{@code StockOutMapper.xml} 左联 {@code edu_class.class_name}</p>
     */
    @Excel(name = "班级名称")
    private String className;

    /**
     * 关联年级名称（联表查询扩展字段，非 {@code edu_stock_out} 表字段）。
     * <p>映射来源：{@code StockOutMapper.xml} 左联 {@code edu_class.grade}</p>
     */
    @Excel(name = "年级")
    private String grade;

    /**
     * 出库单明细列表（一对多聚合子项，非 {@code edu_stock_out} 表字段）。
     * <p>数据来源：新增出库时由前端/上游服务传入并用于校验及扣减库存；详情查询时由 {@code StockOutServiceImpl.selectEduStockOutByOutId} 查询 {@code edu_stock_out_item} 后回填。</p>
     */
    private java.util.List<StockOutItem> itemList;

    /**
     * 本次出库物品总数量（服务端聚合统计字段，非 {@code edu_stock_out} 表字段）。
     * <p>计算逻辑：在 {@code StockOutServiceImpl.selectEduStockOutByOutId} 中遍历 {@code itemList} 累加非空 {@code quantity} 得到。</p>
     */
    private Long totalQuantity;

    /**
     * 关联印刷登记 ID（联表查询扩展字段，非 {@code edu_stock_out} 表字段）。
     * <p>映射来源：{@code StockOutMapper.xml} 从 {@code edu_print_record} 按 {@code out_id} 聚合 {@code min(print_id)} 获得；若属于印刷用纸出库则返回对应印刷任务主键。</p>
     */
    @Excel(name = "关联印刷登记ID")
    private Long printId;

    /**
     * 关联印刷登记名称（联表查询扩展字段，非 {@code edu_stock_out} 表字段）。
     * <p>映射来源：{@code StockOutMapper.xml} 从 {@code edu_print_record} 按 {@code out_id} 聚合 {@code min(print_name)} 获得，用于台账识别印刷任务名称及模糊检索。</p>
     */
    @Excel(name = "关联印刷登记名称")
    private String printName;

    /**
     * 领用人所属部门名称（联表查询扩展字段，非 {@code edu_stock_out} 表字段）。
     * <p>映射来源：{@code StockOutMapper.xml} 按 {@code receiver} 匹配未删除 {@code sys_user.nick_name} 并内联 {@code sys_dept.dept_name}，若无匹配则通过 {@code coalesce} 兜底为空字符串 {@code ""}。</p>
     */
    @Excel(name = "所属部门")
    private String dept;

    /**
     * 获取领用人所属部门名称。
     *
     * <p><b>业务逻辑：</b>直接返回由 {@code StockOutMapper.xml} 联表 {@code sys_user}/{@code sys_dept} 注入的部门名称，未匹配时在 SQL 层已通过 {@code coalesce} 兜底为 {@code ""}。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>无异常抛出；实体仅做内存字段构造且未经过查询填充时可能返回 {@code null}。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutController.list/export/getInfo}（JSON 序列化与 Excel 导出反射读取）、{@code DoupiScreenController}（大屏数据组装）。</li>
     *     <li>内部依赖：无（直接访问成员字段 {@code dept}）。</li>
     *     <li>下游交互：读取 {@code StockOutMapper.selectEduStockOutList/selectEduStockOutByOutId} 从 {@code edu_stock_out} 联表 {@code sys_user}、{@code sys_dept} 映射的结果。</li>
     *     <li>返回流向：流向前端出库台账表格列、Excel 导出列及大屏响应体。</li>
     * </ul>
     *
     * @return 领用人所属部门名称（联表兜底为 {@code ""}，未查询赋值时为 {@code null}）
     */
    public String getDept() {
        return dept;
    }

    /**
     * 设置领用人所属部门名称。
     *
     * <p><b>业务逻辑：</b>将联表查询出的领用人部门名称写入实体，供 MyBatis 结果映射或业务层组装使用。</p>
     * <p><b>入参说明：</b>{@code dept} - 所属部门名称，可为 {@code null} 或空字符串，无特殊格式约束。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：MyBatis {@code StockOutMapper.xml} 结果集映射、Spring MVC 参数绑定。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：仅写入当前实例内存字段 {@code dept}（非持久化列，不直接写入 {@code edu_stock_out}）。</li>
     *     <li>返回流向：无返回值，赋值后供 {@link #getDept()} 读取。</li>
     * </ul>
     *
     * @param dept 所属部门名称
     */
    public void setDept(String dept) {
        this.dept = dept;
    }

    /**
     * 获取关联印刷登记 ID。
     *
     * <p><b>业务逻辑：</b>返回与当前出库单关联的印刷登记主键（仅印刷用纸/耗材出库场景有值）。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>非印刷关联出库单返回 {@code null}，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutController.list/export/getInfo} 序列化与导出读取；{@code StockOutMapper.xml} 动态条件 {@code #{printId}} 参数读取。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code StockOutMapper.xml} 子查询关联 {@code edu_print_record.print_id}。</li>
     *     <li>返回流向：传递至前端出库单详情/列表或作为 MyBatis 查询过滤条件。</li>
     * </ul>
     *
     * @return 关联印刷登记 ID，未关联时返回 {@code null}
     */
    public Long getPrintId() {
        return printId;
    }

    /**
     * 设置关联印刷登记 ID。
     *
     * <p><b>业务逻辑：</b>写入关联的印刷登记主键，用于前端按印刷单号检索或 MyBatis 联表结果填充。</p>
     * <p><b>入参说明：</b>{@code printId} - 印刷登记主键 ID，可为 {@code null}。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：MyBatis {@code StockOutMapper.xml} 结果映射、{@code StockOutController.list} 查询参数绑定。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接写库交互，仅作为内存字段或查询条件传入 {@code StockOutMapper}。</li>
     *     <li>返回流向：供 {@link #getPrintId()} 及 MyBatis OGNL 表达式读取。</li>
     * </ul>
     *
     * @param printId 关联印刷登记 ID
     */
    public void setPrintId(Long printId) {
        this.printId = printId;
    }

    /**
     * 获取关联印刷登记名称。
     *
     * <p><b>业务逻辑：</b>返回印刷用纸出库单对应的印刷任务名称。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>非印刷场景或未联表查询时返回 {@code null}，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutController.list/export/getInfo}、{@code StockOutMapper.selectEduStockOutList}（模糊查询参数 {@code #{printName}}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：关联查询表 {@code edu_print_record.print_name}。</li>
     *     <li>返回流向：展示于前端出库单列表/导出表格，或作为查询过滤条件。</li>
     * </ul>
     *
     * @return 关联印刷登记名称，可为 {@code null}
     */
    public String getPrintName() {
        return printName;
    }

    /**
     * 设置关联印刷登记名称。
     *
     * <p><b>业务逻辑：</b>写入关联印刷登记名称字段，供查询入参或联表结果填充使用。</p>
     * <p><b>入参说明：</b>{@code printName} - 印刷任务名称，支持模糊查询入参，可为 {@code null}。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：MyBatis {@code StockOutMapper.xml} 结果映射、{@code StockOutController.list/export} 查询参数绑定。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接写库交互。</li>
     *     <li>返回流向：供 {@link #getPrintName()} 读取。</li>
     * </ul>
     *
     * @param printName 关联印刷登记名称
     */
    public void setPrintName(String printName) {
        this.printName = printName;
    }

    /**
     * 获取关联班级名称。
     *
     * <p><b>业务逻辑：</b>返回学生领书或班级领用出库单关联的班级名称。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>无 {@code classId} 关联时返回 {@code null}，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutController.list/export/getInfo} 序列化与导出读取。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：读取 {@code StockOutMapper.xml} 左联 {@code edu_class.class_name} 的映射结果。</li>
     *     <li>返回流向：输出至前端展示与 Excel 台账列。</li>
     * </ul>
     *
     * @return 关联班级名称，可为 {@code null}
     */
    public String getClassName() {
        return className;
    }

    /**
     * 设置关联班级名称。
     *
     * <p><b>业务逻辑：</b>写入联表查询所得的班级名称。</p>
     * <p><b>入参说明：</b>{@code className} - 班级名称字符串，可为 {@code null}。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：MyBatis {@code StockOutMapper.xml} 结果集填充。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：仅更新内存字段 {@code className}。</li>
     *     <li>返回流向：供 {@link #getClassName()} 读取。</li>
     * </ul>
     *
     * @param className 关联班级名称
     */
    public void setClassName(String className) {
        this.className = className;
    }

    /**
     * 获取关联年级名称。
     *
     * <p><b>业务逻辑：</b>返回关联班级所属的年级名称。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>未关联班级时返回 {@code null}，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutController.list/export/getInfo} 序列化与 Excel 导出。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：读取 {@code StockOutMapper.xml} 左联 {@code edu_class.grade} 的映射结果。</li>
     *     <li>返回流向：输出至前端展示与导出文件。</li>
     * </ul>
     *
     * @return 关联年级名称，可为 {@code null}
     */
    public String getGrade() {
        return grade;
    }

    /**
     * 设置关联年级名称。
     *
     * <p><b>业务逻辑：</b>写入联表查询所得的年级名称。</p>
     * <p><b>入参说明：</b>{@code grade} - 年级名称字符串，可为 {@code null}。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：MyBatis {@code StockOutMapper.xml} 结果集填充。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：仅更新内存字段 {@code grade}。</li>
     *     <li>返回流向：供 {@link #getGrade()} 读取。</li>
     * </ul>
     *
     * @param grade 关联年级名称
     */
    public void setGrade(String grade) {
        this.grade = grade;
    }

    /**
     * 获取出库单明细列表。
     *
     * <p><b>业务逻辑：</b>返回当前出库单挂载的 {@link StockOutItem} 明细集合，用于新增入库扣减或详情展示。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>列表分页查询未装配明细时可能为 {@code null}；新增出库时在 {@code StockOutServiceImpl.insertEduStockOut} 中校验若为 {@code null} 或空集合则抛出 {@code ServiceException("出库明细列表不能为空！")}。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutServiceImpl.insertEduStockOut}（读取明细逐项校验并扣减库存）、{@code StockOutController.getInfo}（详情 JSON 序列化）。</li>
     *     <li>内部依赖：依赖 {@link StockOutItem} 集合元素。</li>
     *     <li>下游交互：对应子表 {@code edu_stock_out_item}（通过 {@code StockOutItemMapper} 读写）。</li>
     *     <li>返回流向：供库存扣减循环、批量插明细及前端详情抽屉渲染使用。</li>
     * </ul>
     *
     * @return 出库单明细列表，未加载时可能为 {@code null}
     */
    public java.util.List<StockOutItem> getItemList() {
        return itemList;
    }

    /**
     * 设置出库单明细列表。
     *
     * <p><b>业务逻辑：</b>将前端提交的明细数组或服务端查询到的子表明细装配到出库单主对象中。</p>
     * <p><b>入参说明：</b>{@code itemList} - {@link StockOutItem} 列表；新增业务要求至少包含 1 条有效明细且每条需具备 {@code goodsId} 与正整数 {@code quantity}。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutController.add}（Jackson 反序列化）、{@code StockOutServiceImpl.selectEduStockOutByOutId}（回填明细）、{@code EduMaterialRecordServiceImpl}、{@code EduPrintRecordServiceImpl}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：在 {@code StockOutServiceImpl.insertEduStockOut} 中最终通过 {@code StockOutItemMapper.batchInsertStockOutItems} 写入 {@code edu_stock_out_item}。</li>
     *     <li>返回流向：供 {@link #getItemList()} 读取。</li>
     * </ul>
     *
     * @param itemList 出库单明细列表
     */
    public void setItemList(java.util.List<StockOutItem> itemList) {
        this.itemList = itemList;
    }

    /**
     * 获取出库单物品总数量。
     *
     * <p><b>业务逻辑：</b>返回明细数量累加后的出库总量，用于单据详情汇总展示。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>仅在调用 {@code StockOutServiceImpl.selectEduStockOutByOutId} 后有值，其余查询路径返回 {@code null}；不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutController.getInfo}（详情接口序列化返回前端）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：由 {@code StockOutServiceImpl.selectEduStockOutByOutId} 汇总 {@code edu_stock_out_item.quantity} 计算得出。</li>
     *     <li>返回流向：传递至前端出库单详情页展示总计件数/张数。</li>
     * </ul>
     *
     * @return 出库总数量，未计算时为 {@code null}
     */
    public Long getTotalQuantity() {
        return totalQuantity;
    }

    /**
     * 设置出库单物品总数量。
     *
     * <p><b>业务逻辑：</b>写入由服务层汇总计算得到的出库总数量。</p>
     * <p><b>入参说明：</b>{@code totalQuantity} - 汇总后的出库总数量，通常为非负长整型。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutServiceImpl.selectEduStockOutByOutId}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：仅更新内存字段 {@code totalQuantity}。</li>
     *     <li>返回流向：供 {@link #getTotalQuantity()} 读取。</li>
     * </ul>
     *
     * @param totalQuantity 出库总数量
     */
    public void setTotalQuantity(Long totalQuantity) {
        this.totalQuantity = totalQuantity;
    }

    /**
     * 设置出库单主键 ID。
     *
     * <p><b>业务逻辑：</b>写入出库单主键；新增插入数据库时由 MyBatis {@code useGeneratedKeys="true"} 自动回填自增 ID。</p>
     * <p><b>入参说明：</b>{@code outId} - 出库单主键 ID，更新/作废场景需非空。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutMapper.xml}（新增主键回填、查询映射）、{@code StockOutServiceImpl.cancelEduStockOut}、{@code StockOutController.edit}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：映射至 {@code edu_stock_out.out_id}。</li>
     *     <li>返回流向：供 {@link #getOutId()}、子表关联 {@code item.setOutId(stockOut.getOutId())} 及调用方回写关联外键（如 {@code EduPrintRecord.outId}）。</li>
     * </ul>
     *
     * @param outId 出库单主键 ID
     */
    public void setOutId(Long outId) 
    {
        this.outId = outId;
    }

    /**
     * 获取出库单主键 ID。
     *
     * <p><b>业务逻辑：</b>返回出库单主键标识，用于主键定位更新、作废退库、基准单据校验及子表明细绑定。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>新增入库前可能为 {@code null}；{@code StockOutServiceImpl.isHistoricalBaselineStockOut} 中已做空值保护，为空时返回 {@code false}。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutServiceImpl}（{@code insertEduStockOut}、{@code isHistoricalBaselineStockOut}）、{@code EduMaterialRecordServiceImpl}、{@code EduPrintRecordServiceImpl}、{@code StockOutController}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：作为 {@code StockOutMapper.updateEduStockOut} 的 {@code WHERE out_id = #{outId}} 主键条件。</li>
     *     <li>返回流向：回写关联业务表 {@code out_id}、写入子表 {@code edu_stock_out_item.out_id} 及返回前端。</li>
     * </ul>
     *
     * @return 出库单主键 ID，新增落库前可为 {@code null}
     */
    public Long getOutId() 
    {
        return outId;
    }

    /**
     * 设置出库单号。
     *
     * <p><b>业务逻辑：</b>设置单据流水编码；实际落库时由 {@code StockOutServiceImpl.insertEduStockOut} 调用序列号服务覆盖生成。</p>
     * <p><b>入参说明：</b>{@code outNo} - 出库单号（格式 {@code CK + yyyyMMdd + 3位流水号}），列表模糊检索时可传部分关键字。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutServiceImpl.insertEduStockOut}、{@code EduMaterialRecordServiceImpl}、{@code StockOutController.list}、{@code StockOutMapper.xml}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：持久化至 {@code edu_stock_out.out_no}。</li>
     *     <li>返回流向：供 {@link #getOutNo()} 读取。</li>
     * </ul>
     *
     * @param outNo 出库单号
     */
    public void setOutNo(String outNo) 
    {
        this.outNo = outNo;
    }

    /**
     * 获取出库单号。
     *
     * <p><b>业务逻辑：</b>返回出库单业务流水号，用于台账展示、日志提示及异常文案拼接。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>未赋值时返回 {@code null}，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutServiceImpl.deleteEduStockOutByOutId}（拼接基准锁定异常提示）、{@code StockOutController}、{@code StockOutMapper.xml}（模糊条件 {@code #{outNo}}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code edu_stock_out.out_no}。</li>
     *     <li>返回流向：传递至前端列表、Excel 导出文件及异常消息。</li>
     * </ul>
     *
     * @return 出库单号，未设置时为 {@code null}
     */
    public String getOutNo() 
    {
        return outNo;
    }

    /**
     * 设置出库类型。
     *
     * <p><b>业务逻辑：</b>指定出库业务分类，决定服务层是否按文印基础单位“张”执行拆零扣减。</p>
     * <p><b>入参说明：</b>{@code outType} - 出库类型编码（{@code "1"}=教师领用，{@code "2"}=学生领书，{@code "3"}=印刷用纸/文印耗材出库）。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutController.add/edit/list}、{@code EduMaterialRecordServiceImpl}（设 {@code "1"} 或 {@code "2"}）、{@code EduPrintRecordServiceImpl}（设 {@code "3"}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：持久化至 {@code edu_stock_out.out_type}。</li>
     *     <li>返回流向：供 {@link #getOutType()} 读取。</li>
     * </ul>
     *
     * @param outType 出库类型编码
     */
    public void setOutType(String outType) 
    {
        this.outType = outType;
    }

    /**
     * 获取出库类型。
     *
     * <p><b>业务逻辑：</b>返回出库类型编码；服务层据此与物品换算率共同判定是否走“按张拆零扣减/回退”分支。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>服务层使用 {@code "3".equals(stockOut.getOutType())} 判等，对 {@code null} 安全。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutServiceImpl.insertEduStockOut/cancelEduStockOut}、{@code StockOutController}、{@code DoupiScreenController}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code edu_stock_out.out_type}。</li>
     *     <li>返回流向：控制库存扣减/回退算法分支，并输出至前端与导出文件。</li>
     * </ul>
     *
     * @return 出库类型编码（{@code "1"}/{@code "2"}/{@code "3"}），未设置时为 {@code null}
     */
    public String getOutType() 
    {
        return outType;
    }

    /**
     * 设置领用人或领用班级。
     *
     * <p><b>业务逻辑：</b>写入领用对象展示名称，供主表持久化及后续按昵称关联部门使用。</p>
     * <p><b>入参说明：</b>{@code receiver} - 领用人姓名/昵称或班级名称，可为 {@code null}。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutController.add/edit/list}、{@code EduMaterialRecordServiceImpl}、{@code EduPrintRecordServiceImpl}、{@code StockOutMapper.xml}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：持久化至 {@code edu_stock_out.receiver}。</li>
     *     <li>返回流向：供 {@link #getReceiver()} 读取。</li>
     * </ul>
     *
     * @param receiver 领用人或领用班级名称
     */
    public void setReceiver(String receiver) 
    {
        this.receiver = receiver;
    }

    /**
     * 获取领用人或领用班级。
     *
     * <p><b>业务逻辑：</b>返回出库单记录的领用人或班级名称。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>允许为 {@code null}，列表查询时仅当非空字符串才拼接 {@code LIKE} 条件。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutController}、{@code DoupiScreenController}、{@code StockOutMapper.xml}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code edu_stock_out.receiver}。</li>
     *     <li>返回流向：输出至前端展示、Excel 导出及大屏动态流。</li>
     * </ul>
     *
     * @return 领用人或领用班级名称，可为 {@code null}
     */
    public String getReceiver() 
    {
        return receiver;
    }

    /**
     * 设置关联班级 ID。
     *
     * <p><b>业务逻辑：</b>绑定班级领用或学生领书场景下的班级主键。</p>
     * <p><b>入参说明：</b>{@code classId} - 班级主键 ID，对应 {@code edu_class.class_id}，非班级场景可为 {@code null}。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutController.add/edit/list}、{@code EduMaterialRecordServiceImpl}、{@code StockOutMapper.xml}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：持久化至 {@code edu_stock_out.class_id}。</li>
     *     <li>返回流向：供 {@link #getClassId()} 读取。</li>
     * </ul>
     *
     * @param classId 关联班级 ID
     */
    public void setClassId(Long classId) 
    {
        this.classId = classId;
    }

    /**
     * 获取关联班级 ID。
     *
     * <p><b>业务逻辑：</b>返回出库单关联的班级主键。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>非班级领用单据返回 {@code null}，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutController}、{@code StockOutMapper.xml}（插入/更新/等值查询）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code edu_stock_out.class_id}。</li>
     *     <li>返回流向：用于前端表单回显及 SQL 精确过滤。</li>
     * </ul>
     *
     * @return 关联班级 ID，可为 {@code null}
     */
    public Long getClassId() 
    {
        return classId;
    }

    /**
     * 设置出库时间。
     *
     * <p><b>业务逻辑：</b>写入实际发生出库的日期时间；新增时若未设置，服务层自动补齐当前系统时间。</p>
     * <p><b>入参说明：</b>{@code outTime} - 出库日期时间对象，前端按 {@code yyyy-MM-dd} 反序列化传入，可为 {@code null}。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutServiceImpl.insertEduStockOut}、{@code EduPrintRecordServiceImpl}、{@code StockOutController}、{@code StockOutMapper.xml}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：持久化至 {@code edu_stock_out.out_time}。</li>
     *     <li>返回流向：供 {@link #getOutTime()} 读取。</li>
     * </ul>
     *
     * @param outTime 出库时间
     */
    public void setOutTime(Date outTime) 
    {
        this.outTime = outTime;
    }

    /**
     * 获取出库时间。
     *
     * <p><b>业务逻辑：</b>返回出库时间，新增入库前用于判断是否需由服务端兜底填充当前日期。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>未赋值时返回 {@code null}，在 {@code StockOutServiceImpl.insertEduStockOut} 中判空后自动填充 {@code DateUtils.getNowDate()}。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutServiceImpl.insertEduStockOut}、{@code StockOutController}、{@code DoupiScreenController}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code edu_stock_out.out_time}。</li>
     *     <li>返回流向：经 Jackson 按 {@code yyyy-MM-dd} 格式化后返回前端或导出至 Excel。</li>
     * </ul>
     *
     * @return 出库时间，未设置时为 {@code null}
     */
    public Date getOutTime() 
    {
        return outTime;
    }

    /**
     * 设置经办人名称。
     *
     * <p><b>业务逻辑：</b>写入经办人名称快照；若新增入参为空，服务层按“当前登录用户昵称 → createBy → 管理员”顺序兜底。</p>
     * <p><b>入参说明：</b>{@code operator} - 经办人姓名或昵称，可为 {@code null}。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutServiceImpl.insertEduStockOut}、{@code EduPrintRecordServiceImpl}、{@code StockOutController}、{@code StockOutMapper.xml}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：持久化至 {@code edu_stock_out.operator}。</li>
     *     <li>返回流向：供 {@link #getOperator()} 读取。</li>
     * </ul>
     *
     * @param operator 经办人名称
     */
    public void setOperator(String operator) 
    {
        this.operator = operator;
    }

    /**
     * 获取经办人名称。
     *
     * <p><b>业务逻辑：</b>返回出库单经办人名称快照，兼作列表模糊筛选参数。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>未赋值时返回 {@code null}，在 {@code StockOutServiceImpl.insertEduStockOut} 中会进行空串校验并兜底。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutServiceImpl.insertEduStockOut}、{@code StockOutController}、{@code StockOutMapper.xml}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code edu_stock_out.operator}。</li>
     *     <li>返回流向：输出至前端展示、Excel 导出或作为 {@code LIKE} 检索条件。</li>
     * </ul>
     *
     * @return 经办人名称，未设置时为 {@code null}
     */
    public String getOperator() 
    {
        return operator;
    }

    /**
     * 设置经办人用户 ID。
     *
     * <p><b>业务逻辑：</b>写入经办人的系统用户主键，支持后续联表查询实时用户昵称。</p>
     * <p><b>入参说明：</b>{@code operatorId} - 系统用户 ID（关联 {@code sys_user.user_id}），可为 {@code null}。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutServiceImpl.insertEduStockOut}（由 {@code SecurityUtils.getUserId()} 注入）、{@code StockOutMapper.xml}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：持久化至 {@code edu_stock_out.operator_id}。</li>
     *     <li>返回流向：供 {@link #getOperatorId()} 读取。</li>
     * </ul>
     *
     * @param operatorId 经办人用户 ID
     */
    public void setOperatorId(Long operatorId) 
    {
        this.operatorId = operatorId;
    }

    /**
     * 获取经办人用户 ID。
     *
     * <p><b>业务逻辑：</b>返回经办人对应的系统用户 ID。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>历史旧数据未记录 {@code operator_id} 时可能返回 {@code null}，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutServiceImpl.insertEduStockOut}（判空后补全）、{@code StockOutMapper.xml}、{@code StockOutController}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code edu_stock_out.operator_id}。</li>
     *     <li>返回流向：用于插库、更新及前端数据返回。</li>
     * </ul>
     *
     * @return 经办人用户 ID，可为 {@code null}
     */
    public Long getOperatorId() 
    {
        return operatorId;
    }

    /**
     * 设置经办人昵称（联表展示字段）。
     *
     * <p><b>业务逻辑：</b>写入从 {@code sys_user.nick_name} 联表查询出来的实时经办人昵称。</p>
     * <p><b>入参说明：</b>{@code operatorNickName} - 经办人实时昵称，可为 {@code null}。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：MyBatis {@code StockOutMapper.xml} 结果映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：仅更新内存字段 {@code operatorNickName}（非主表写入字段）。</li>
     *     <li>返回流向：供 {@link #getOperatorNickName()} 读取。</li>
     * </ul>
     *
     * @param operatorNickName 经办人实时昵称
     */
    public void setOperatorNickName(String operatorNickName) 
    {
        this.operatorNickName = operatorNickName;
    }

    /**
     * 获取经办人昵称（联表展示字段）。
     *
     * <p><b>业务逻辑：</b>返回联表 {@code sys_user} 取得的实时经办人昵称，用于前端展示最新人员姓名。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>当 {@code operatorId} 为空或对应用户已物理移除时返回 {@code null}，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutController.list/getInfo} JSON 序列化输出。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：读取 {@code StockOutMapper.xml} 左联 {@code sys_user.nick_name} 的结果。</li>
     *     <li>返回流向：返回前端界面展示。</li>
     * </ul>
     *
     * @return 经办人实时昵称，可为 {@code null}
     */
    public String getOperatorNickName() 
    {
        return operatorNickName;
    }

    /**
     * 设置出库单状态。
     *
     * <p><b>业务逻辑：</b>更新单据状态标记（{@code "1"}-正常，{@code "2"}-已作废）。</p>
     * <p><b>入参说明：</b>{@code status} - 状态编码，取值 {@code "1"} 或 {@code "2"}，查询筛选时可为 {@code null}。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutServiceImpl.insertEduStockOut}（初始化为 {@code "1"}）、{@code StockOutServiceImpl.cancelEduStockOut}（置为 {@code "2"}）、{@code StockOutController}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：持久化至 {@code edu_stock_out.status}。</li>
     *     <li>返回流向：供 {@link #getStatus()} 读取。</li>
     * </ul>
     *
     * @param status 出库单状态（{@code "1"}-正常，{@code "2"}-已作废）
     */
    public void setStatus(String status) 
    {
        this.status = status;
    }

    /**
     * 获取出库单状态。
     *
     * <p><b>业务逻辑：</b>返回单据当前生效/作废状态，用于防重复作废校验及删除前置退库判断。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>服务层通过 {@code "2".equals(stockOut.getStatus())} 判等，避免 {@code null} 引发空指针异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutServiceImpl.cancelEduStockOut/deleteEduStockOutByOutId}、{@code StockOutController}、{@code StockOutMapper.xml}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code edu_stock_out.status}。</li>
     *     <li>返回流向：驱动作废幂等拦截、级联退库决策及前端状态标签渲染。</li>
     * </ul>
     *
     * @return 出库单状态编码（{@code "1"} 或 {@code "2"}），未设置时为 {@code null}
     */
    public String getStatus() 
    {
        return status;
    }

    /**
     * 设置逻辑删除标志。
     *
     * <p><b>业务逻辑：</b>设置单据逻辑删除标记（{@code "0"}-正常，{@code "2"}-已删除）。</p>
     * <p><b>入参说明：</b>{@code delFlag} - 删除标志编码，新增单据由服务层统一置为 {@code "0"}。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutServiceImpl.insertEduStockOut}、{@code StockOutMapper.xml}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：持久化至 {@code edu_stock_out.del_flag}。</li>
     *     <li>返回流向：供 {@link #getDelFlag()} 读取。</li>
     * </ul>
     *
     * @param delFlag 逻辑删除标志（{@code "0"}-存在，{@code "2"}-已删除）
     */
    public void setDelFlag(String delFlag) 
    {
        this.delFlag = delFlag;
    }

    /**
     * 获取逻辑删除标志。
     *
     * <p><b>业务逻辑：</b>返回单据逻辑删除状态编码。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>未赋值时返回 {@code null}，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutMapper.xml}（插入/更新语句读取）、{@link #toString()}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code edu_stock_out.del_flag}。</li>
     *     <li>返回流向：用于持久化写入及日志格式化输出。</li>
     * </ul>
     *
     * @return 逻辑删除标志，未设置时为 {@code null}
     */
    public String getDelFlag() 
    {
        return delFlag;
    }

    /**
     * 生成出库单主表核心字段的多行格式化字符串表示（主要用于调试与日志打印）。
     *
     * <p><b>业务逻辑：</b>基于 {@link ToStringBuilder} 与 {@link ToStringStyle#MULTI_LINE_STYLE}，依次拼接出库单持久化核心字段及继承自 {@link BaseEntity} 的审计字段（{@code remark}、{@code createBy}、{@code createTime}、{@code updateBy}、{@code updateTime}）。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>返回值与异常：</b>返回包含各主表字段键值对的多行字符串；各字段允许为 {@code null}，{@link ToStringBuilder} 会安全输出为 {@code <null>}，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：日志框架、测试断言及调试视图隐式调用 {@code String.valueOf(stockOut)}。</li>
     *     <li>内部依赖：调用本类核心持久化属性 getter 及父类 {@link BaseEntity} 审计属性 getter，并委托 {@link ToStringBuilder} 格式化。</li>
     *     <li>下游交互：纯内存字符串构造，不触发数据库或外部接口交互。</li>
     *     <li>返回流向：输出至控制台、日志文件或调试器。</li>
     * </ul>
     *
     * @return 出库单对象多行格式化字符串
     */
    @Override
    public String toString() {
        // 仅输出主表核心持久化字段与基类审计字段，刻意省略 itemList 与联表展示字段以避免日志体积过大或循环引用
        return new ToStringBuilder(this,ToStringStyle.MULTI_LINE_STYLE)
            .append("outId", getOutId())
            .append("outNo", getOutNo())
            .append("outType", getOutType())
            .append("receiver", getReceiver())
            .append("classId", getClassId())
            .append("outTime", getOutTime())
            .append("operator", getOperator())
            .append("remark", getRemark())
            .append("status", getStatus())
            .append("createBy", getCreateBy())
            .append("createTime", getCreateTime())
            .append("updateBy", getUpdateBy())
            .append("updateTime", getUpdateTime())
            .append("delFlag", getDelFlag())
            .toString();
    }
}
