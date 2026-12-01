package com.doupi.edu.domain;

import java.math.BigDecimal;
import com.doupi.common.annotation.Excel;
import com.doupi.common.core.domain.BaseEntity;

/**
 * 提分光荣榜实体对象（映射数据库表 {@code edu_celebration}）
 * <p>
 * 所属模块：教务管理模块（{@code doupi-edu}）<br>
 * 所属分层：{@code Entity/Domain/DTO/VO}（领域实体 / 数据传输承载对象）
 * </p>
 * <p>
 * 核心职责与业务定位：
 * <ul>
 *     <li>承载学生考试提分喜报与光荣榜记录的持久化字段及 Excel 导入导出元数据；</li>
 *     <li>支撑后台教务管理端的提分名单分页查询、单条维护、批量 Excel 智能导入（含自动脱敏与标签推导）及导出；</li>
 *     <li>支撑数字化校园大屏的全量提分光荣榜滚动展示及按考试批次的聚合统计（高分段人数、最高/平均提分等）。</li>
 * </ul>
 * </p>
 * <p>
 * 核心依赖组件与基类：
 * <ul>
 *     <li>继承 {@link BaseEntity}：复用通用审计字段（{@code createBy}/{@code create_by}、{@code createTime}/{@code create_time}、
 *         {@code updateBy}/{@code update_by}、{@code updateTime}/{@code update_time}、{@code remark}/{@code remark}）及扩展查询参数 {@code params}；</li>
 *     <li>注解 {@link Excel}：配合 {@code ExcelUtil} 实现后台导入模板生成与名单数据导出列映射及字典转换；</li>
 *     <li>{@link BigDecimal}：精确存储考试原始分、现考分及提分差值，避免浮点精度误差。</li>
 * </ul>
 * </p>
 * <p>
 * 【调用总览】
 * <ul>
 *     <li>上游调用方：
 *         <ul>
 *             <li>{@code com.doupi.web.controller.edu.EduCelebrationController}（后台管理接口 {@code /edu/celebration/*}：列表分页、全量查询、详情、新增、修改、模板下载、导出）；</li>
 *             <li>{@code com.doupi.web.controller.screen.DoupiScreenController}（大屏展示接口 {@code /screen/celebration/list}）；</li>
 *             <li>{@code com.doupi.edu.service.IEduCelebrationService} / {@code com.doupi.edu.service.impl.EduCelebrationServiceImpl}（CRUD、姓名脱敏、提分值与荣誉标签计算、Excel 批量解析入库）。</li>
 *         </ul>
 *     </li>
 *     <li>下游依赖：
 *         <ul>
 *             <li>{@code com.doupi.edu.mapper.EduCelebrationMapper} 及 {@code EduCelebrationMapper.xml}（执行 {@code edu_celebration} 表的增删改查、批次聚合与统计汇总 SQL）；</li>
 *             <li>{@code com.doupi.common.core.domain.BaseEntity}（提供序列化能力及公共审计属性）；</li>
 *             <li>{@code com.doupi.common.annotation.Excel}（声明导出/模板表头与状态字典翻译规则）。</li>
 *         </ul>
 *     </li>
 * </ul>
 * </p>
 *
 * @author doupi
 */
public class EduCelebration extends BaseEntity
{
    // 显式固定序列化版本号，防止实体增减字段后在缓存或跨节点反序列化时触发 InvalidClassException
    private static final long serialVersionUID = 1L;

    /**
     * 光荣榜记录主键 ID
     * <p>
     * 对应数据库字段：{@code edu_celebration.celebration_id}（BIGINT，自增主键）<br>
     * 业务说明：唯一标识一条学生提分喜报记录；新增时由数据库自增并通过 MyBatis {@code useGeneratedKeys} 回填。
     * </p>
     */
    private Long celebrationId;

    /**
     * 学生真实姓名
     * <p>
     * 对应数据库字段：{@code edu_celebration.student_name}<br>
     * 业务说明：后台教务维护与 Excel 导入时的原始学生姓名；在列表查询中会同时匹配 {@code student_name} 与 {@code masked_name}，
     * 且新增/修改/导入时作为生成脱敏姓名 {@link #maskedName} 的输入来源。
     * </p>
     */
    @Excel(name = "学生姓名")
    private String studentName;

    /**
     * 脱敏后的学生姓名
     * <p>
     * 对应数据库字段：{@code edu_celebration.masked_name}<br>
     * 业务说明：用于校园大屏等对外公开场景展示以保护学生隐私；若新增或导入时未显式填写，
     * 由 {@code EduCelebrationServiceImpl.maskName} 按长度自动脱敏（2 字留首字加 {@code *}，3 字及以上保留首尾中间补 {@code *}）。
     * </p>
     */
    @Excel(name = "脱敏姓名")
    private String maskedName;

    /**
     * 选科组合 / 学科方向
     * <p>
     * 对应数据库字段：{@code edu_celebration.subject}<br>
     * 业务说明：如“物化生”“历政地”“综合”等高中选科组合；Excel 智能导入时若为空默认补齐为“物化生”，列表查询支持模糊匹配。
     * </p>
     */
    @Excel(name = "选科组合")
    private String subject;

    /**
     * 原始分数 / 前次考试分数
     * <p>
     * 对应数据库字段：{@code edu_celebration.before_score}<br>
     * 业务说明：作为提分对比基准的原始成绩（如入学考、高考或前次调考成绩）；Excel 导入解析时统一保留 1 位小数（四舍五入）。
     * </p>
     */
    @Excel(name = "原始分数")
    private BigDecimal beforeScore;

    /**
     * 现考分数 / 提升后分数
     * <p>
     * 对应数据库字段：{@code edu_celebration.after_score}<br>
     * 业务说明：本次考试取得的最新成绩（如二调、三调或本次高考成绩）；用于计算提分值、自动推导荣誉标签以及大屏高分段（>=600/550/500）人数统计。
     * </p>
     */
    @Excel(name = "现考分数")
    private BigDecimal afterScore;

    /**
     * 提升分值（现考分与原始分之差）
     * <p>
     * 对应数据库字段：{@code edu_celebration.upgrade_score}<br>
     * 业务说明：若新增/修改/导入时未显式传入且 {@link #afterScore} 与 {@link #beforeScore} 均非空，由 Service 层自动按 {@code afterScore - beforeScore} 计算；
     * 列表查询默认按该字段降序作为第一排序依据，并用于大屏“提分超百分”人数及平均/最高提分统计。
     * </p>
     */
    @Excel(name = "提分分值")
    private BigDecimal upgradeScore;

    /**
     * 届别 / 考试批次标题
     * <p>
     * 对应数据库字段：{@code edu_celebration.batch_title}<br>
     * 业务说明：标识成绩所属的考试届别或批次（导入默认值为“2026年高考提分光荣榜”），支持大屏与后台按批次分组切换及独立汇总统计。
     * </p>
     */
    @Excel(name = "届别批次")
    private String batchTitle;

    /**
     * 去向 / 荣誉标签
     * <p>
     * 对应数据库字段：{@code edu_celebration.tag}<br>
     * 业务说明：大屏卡片角标展示的荣誉称号；新增或修改时若为空，由 {@code EduCelebrationServiceImpl.computeTag} 自动推导：
     * 现考 >= 660 为“稳录清北”，>= 620 为“C9名校”，>= 600 为“特控高分”，提分 >= 100 为“逆袭百分子”，>= 60 为“卓越提分”，现考 >= 500 为“一本冲刺”，其余为“显著进步”。
     * </p>
     */
    @Excel(name = "荣誉标签")
    private String tag;

    /**
     * 记录启用状态
     * <p>
     * 对应数据库字段：{@code edu_celebration.status}<br>
     * 字典值说明：{@code "0"} = 正常（在大屏展示及统计汇总范围内），{@code "1"} = 停用（仅后台管理可见，不参与大屏滚动与统计）。
     * </p>
     */
    // 导出 Excel 时通过 readConverterExp 将内部状态码 0/1 转换为可读中文文本
    @Excel(name = "状态", readConverterExp = "0=正常,1=停用")
    private String status;

    /**
     * 排序权重
     * <p>
     * 对应数据库字段：{@code edu_celebration.order_num}<br>
     * 业务说明：辅助展示顺序，数值越小越靠前；在 {@code selectEduCelebrationList} 中作为 {@code upgrade_score DESC} 之后的次级升序排序字段。
     * </p>
     */
    private Integer orderNum;

    /**
     * 获取光荣榜记录主键 ID
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：记录尚未入库持久化前返回 {@code null}，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Jackson JSON 序列化器、MyBatis 动态 SQL 参数读取（{@code updateEduCelebration} WHERE 条件）。</li>
     *     <li>内部依赖：无（直接读取 {@link #celebrationId} 字段）。</li>
     *     <li>下游交互：关联数据库表 {@code edu_celebration.celebration_id}。</li>
     *     <li>返回流向：返回至 {@code EduCelebrationController} / {@code DoupiScreenController} 的响应 JSON 或 MyBatis 更新条件。</li>
     * </ul>
     * </p>
     *
     * @return 光荣榜记录主键 ID；未赋值或未入库时为 {@code null}
     */
    public Long getCelebrationId() { return celebrationId; }

    /**
     * 设置光荣榜记录主键 ID
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null}（新增场景由数据库自增生成），不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 请求参数/JSON 反序列化（{@code PUT /edu/celebration}）、MyBatis {@code EduCelebrationResult} 结果映射与 {@code insertEduCelebration} 主键回填。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #celebrationId} 字段）。</li>
     *     <li>下游交互：写入结果供后续更新 SQL 定位 {@code edu_celebration.celebration_id}。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param celebrationId 光荣榜记录主键 ID，可为 {@code null}
     */
    public void setCelebrationId(Long celebrationId) { this.celebrationId = celebrationId; }

    /**
     * 获取学生真实姓名
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：未设置时返回 {@code null}，调用方需判空处理，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code EduCelebrationServiceImpl.insertEduCelebration} / {@code updateEduCelebration}（判断是否触发姓名脱敏）、{@code ExcelUtil} 导出反射读取、MyBatis SQL 参数绑定。</li>
     *     <li>内部依赖：无（直接读取 {@link #studentName} 字段）。</li>
     *     <li>下游交互：映射表字段 {@code edu_celebration.student_name}。</li>
     *     <li>返回流向：传递给脱敏工具 {@code maskName}、SQL 条件/写入参数及导出/响应数据。</li>
     * </ul>
     * </p>
     *
     * @return 学生真实姓名；未赋值时为 {@code null}
     */
    public String getStudentName() { return studentName; }

    /**
     * 设置学生真实姓名
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null} 或空串（查询条件下表示不按姓名过滤），不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 参数绑定（{@code GET /edu/celebration/list}、{@code POST/PUT /edu/celebration}）、{@code EduCelebrationServiceImpl.importCelebration}、MyBatis 结果映射。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #studentName} 字段）。</li>
     *     <li>下游交互：供 Service 层生成脱敏名并持久化至 {@code edu_celebration.student_name}。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param studentName 学生真实姓名，可为 {@code null}
     */
    public void setStudentName(String studentName) { this.studentName = studentName; }

    /**
     * 获取脱敏后的学生姓名
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：未赋值时返回 {@code null}，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code EduCelebrationServiceImpl.insertEduCelebration}（检查是否需自动补齐脱敏名）、{@code ExcelUtil} 导出、MyBatis 写入映射、前端/大屏 JSON 序列化。</li>
     *     <li>内部依赖：无（直接读取 {@link #maskedName} 字段）。</li>
     *     <li>下游交互：映射表字段 {@code edu_celebration.masked_name}。</li>
     *     <li>返回流向：输出至管理后台与数据大屏（{@code /screen/celebration/list}、{@code /edu/celebration/all}）用于隐私脱敏展示。</li>
     * </ul>
     * </p>
     *
     * @return 脱敏后的学生姓名；未赋值时为 {@code null}
     */
    public String getMaskedName() { return maskedName; }

    /**
     * 设置脱敏后的学生姓名
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null} 或空串（新增时为空会由 Service 自动脱敏补齐），不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code EduCelebrationServiceImpl.insertEduCelebration} / {@code updateEduCelebration} / {@code importCelebration}、Spring MVC JSON 反序列化、MyBatis 结果映射。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #maskedName} 字段）。</li>
     *     <li>下游交互：最终持久化至 {@code edu_celebration.masked_name}。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param maskedName 脱敏后的学生姓名，可为 {@code null}
     */
    public void setMaskedName(String maskedName) { this.maskedName = maskedName; }

    /**
     * 获取选科组合 / 学科方向
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：未设置时返回 {@code null}，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis {@code EduCelebrationMapper.xml} 动态查询与持久化参数读取、{@code ExcelUtil} 导出、Jackson 序列化。</li>
     *     <li>内部依赖：无（直接读取 {@link #subject} 字段）。</li>
     *     <li>下游交互：映射表字段 {@code edu_celebration.subject}。</li>
     *     <li>返回流向：返回至前端列表、大屏喜报卡片及导出 Excel 表格。</li>
     * </ul>
     * </p>
     *
     * @return 选科组合字符串；未赋值时为 {@code null}
     */
    public String getSubject() { return subject; }

    /**
     * 设置选科组合 / 学科方向
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null}（导入场景下若为空由 Service 默认设置为“物化生”），不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 参数绑定、{@code EduCelebrationServiceImpl.importCelebration}、MyBatis 结果映射。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #subject} 字段）。</li>
     *     <li>下游交互：持久化至 {@code edu_celebration.subject} 或作为模糊查询过滤条件。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param subject 选科组合（如“物化生”“历政地”等），可为 {@code null}
     */
    public void setSubject(String subject) { this.subject = subject; }

    /**
     * 获取原始分数 / 前次考试分数
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：未设置时返回 {@code null}，参与差值计算前调用方需判空，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code EduCelebrationServiceImpl.insertEduCelebration} / {@code updateEduCelebration}（计算提分值）、MyBatis SQL 参数绑定、{@code ExcelUtil} 导出、Jackson 序列化。</li>
     *     <li>内部依赖：无（直接读取 {@link #beforeScore} 字段）。</li>
     *     <li>下游交互：映射表字段 {@code edu_celebration.before_score}。</li>
     *     <li>返回流向：用于提分差值计算以及接口/导出数据输出。</li>
     * </ul>
     * </p>
     *
     * @return 原始分数；未赋值时为 {@code null}
     */
    public BigDecimal getBeforeScore() { return beforeScore; }

    /**
     * 设置原始分数 / 前次考试分数
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null}，建议使用 {@link BigDecimal} 精确数值，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC JSON 反序列化、{@code EduCelebrationServiceImpl.importCelebration}、MyBatis 结果映射。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #beforeScore} 字段）。</li>
     *     <li>下游交互：供 Service 层计算 {@code upgradeScore} 并写入 {@code edu_celebration.before_score}。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param beforeScore 原始分数，可为 {@code null}
     */
    public void setBeforeScore(BigDecimal beforeScore) { this.beforeScore = beforeScore; }

    /**
     * 获取现考分数 / 提升后分数
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：未设置时返回 {@code null}，用于差值与标签计算前需判空，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code EduCelebrationServiceImpl.insertEduCelebration} / {@code updateEduCelebration}（计算提分值与荣誉标签）、MyBatis 持久化读取、{@code ExcelUtil} 导出、Jackson 序列化。</li>
     *     <li>内部依赖：无（直接读取 {@link #afterScore} 字段）。</li>
     *     <li>下游交互：映射表字段 {@code edu_celebration.after_score}。</li>
     *     <li>返回流向：传递给标签推导逻辑 {@code computeTag}、数据库持久化及大屏/管理端展示。</li>
     * </ul>
     * </p>
     *
     * @return 现考分数；未赋值时为 {@code null}
     */
    public BigDecimal getAfterScore() { return afterScore; }

    /**
     * 设置现考分数 / 提升后分数
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null}，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC JSON 反序列化、{@code EduCelebrationServiceImpl.importCelebration}、MyBatis 结果映射。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #afterScore} 字段）。</li>
     *     <li>下游交互：最终写入 {@code edu_celebration.after_score}，并影响大屏各高分段指标统计。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param afterScore 现考分数，可为 {@code null}
     */
    public void setAfterScore(BigDecimal afterScore) { this.afterScore = afterScore; }

    /**
     * 获取提升分值
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：未设置且未经过 Service 自动计算前返回 {@code null}，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code EduCelebrationServiceImpl.insertEduCelebration} / {@code updateEduCelebration}（检查是否需自动计算差值及推导标签）、MyBatis 持久化读取、{@code ExcelUtil} 导出、Jackson 序列化。</li>
     *     <li>内部依赖：无（直接读取 {@link #upgradeScore} 字段）。</li>
     *     <li>下游交互：映射表字段 {@code edu_celebration.upgrade_score}。</li>
     *     <li>返回流向：用于荣誉标签判定、数据库落库及管理端/大屏排序展示。</li>
     * </ul>
     * </p>
     *
     * @return 提升分值；未赋值时为 {@code null}
     */
    public BigDecimal getUpgradeScore() { return upgradeScore; }

    /**
     * 设置提升分值
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null}（此时 Service 层会尝试用 {@code afterScore - beforeScore} 自动补算），支持正负或零值，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code EduCelebrationServiceImpl.insertEduCelebration} / {@code updateEduCelebration} / {@code importCelebration}、Spring MVC 反序列化、MyBatis 结果映射。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #upgradeScore} 字段）。</li>
     *     <li>下游交互：持久化至 {@code edu_celebration.upgrade_score}。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param upgradeScore 提升分值，可为 {@code null}
     */
    public void setUpgradeScore(BigDecimal upgradeScore) { this.upgradeScore = upgradeScore; }

    /**
     * 获取届别 / 考试批次标题
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：未设置时返回 {@code null}，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis {@code EduCelebrationMapper.xml} 动态查询过滤与插入/更新参数读取、{@code ExcelUtil} 导出、Jackson 序列化。</li>
     *     <li>内部依赖：无（直接读取 {@link #batchTitle} 字段）。</li>
     *     <li>下游交互：映射表字段 {@code edu_celebration.batch_title}。</li>
     *     <li>返回流向：返回给前端页面与大屏，用于标识记录归属考试批次。</li>
     * </ul>
     * </p>
     *
     * @return 届别批次标题；未赋值时为 {@code null}
     */
    public String getBatchTitle() { return batchTitle; }

    /**
     * 设置届别 / 考试批次标题
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null} 或空串（查询时表示跨全量批次查询），不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 参数绑定、{@code EduCelebrationServiceImpl.importCelebration}、MyBatis 结果映射。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #batchTitle} 字段）。</li>
     *     <li>下游交互：用于 {@code edu_celebration.batch_title} 的持久化及筛选查询。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param batchTitle 届别批次标题，可为 {@code null}
     */
    public void setBatchTitle(String batchTitle) { this.batchTitle = batchTitle; }

    /**
     * 获取去向 / 荣誉标签
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：未设置时返回 {@code null}，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code EduCelebrationServiceImpl.insertEduCelebration} / {@code updateEduCelebration}（判断是否需自动推导标签）、MyBatis SQL 参数绑定、{@code ExcelUtil} 导出、Jackson 序列化。</li>
     *     <li>内部依赖：无（直接读取 {@link #tag} 字段）。</li>
     *     <li>下游交互：映射表字段 {@code edu_celebration.tag}。</li>
     *     <li>返回流向：输出至前端表格和大屏荣誉徽章展示。</li>
     * </ul>
     * </p>
     *
     * @return 荣誉标签字符串；未赋值时为 {@code null}
     */
    public String getTag() { return tag; }

    /**
     * 设置去向 / 荣誉标签
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null} 或空串（新增/修改时为空会由 {@code computeTag} 自动填充），不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code EduCelebrationServiceImpl.insertEduCelebration} / {@code updateEduCelebration} / {@code importCelebration}、Spring MVC 参数绑定、MyBatis 结果映射。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #tag} 字段）。</li>
     *     <li>下游交互：写入 {@code edu_celebration.tag} 或用于列表精确筛选。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param tag 去向或荣誉标签，可为 {@code null}
     */
    public void setTag(String tag) { this.tag = tag; }

    /**
     * 获取记录启用状态
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：未设置时返回 {@code null}，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis {@code EduCelebrationMapper.xml} 条件过滤与写库、{@code ExcelUtil} 导出字典转换、Jackson 序列化。</li>
     *     <li>内部依赖：无（直接读取 {@link #status} 字段）。</li>
     *     <li>下游交互：映射表字段 {@code edu_celebration.status}。</li>
     *     <li>返回流向：返回至管理后台与大屏接口，控制展示状态标识。</li>
     * </ul>
     * </p>
     *
     * @return 状态码（{@code "0"} 正常，{@code "1"} 停用）；未赋值时为 {@code null}
     */
    public String getStatus() { return status; }

    /**
     * 设置记录启用状态
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null}（后台列表查询不过滤状态）；大屏接口会显式强制设为 {@code "0"}，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code EduCelebrationController.all}、{@code DoupiScreenController.getCelebrationList}、{@code EduCelebrationServiceImpl.importCelebration}、Spring MVC 参数绑定、MyBatis 结果映射。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #status} 字段）。</li>
     *     <li>下游交互：用于过滤或更新 {@code edu_celebration.status}。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param status 状态码（{@code "0"} 正常，{@code "1"} 停用），可为 {@code null}
     */
    public void setStatus(String status) { this.status = status; }

    /**
     * 获取排序权重
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：未设置时返回 {@code null}，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis {@code insertEduCelebration} / {@code updateEduCelebration} 参数读取、Jackson 序列化。</li>
     *     <li>内部依赖：无（直接读取 {@link #orderNum} 字段）。</li>
     *     <li>下游交互：映射表字段 {@code edu_celebration.order_num}。</li>
     *     <li>返回流向：返回至管理后台表单编辑页及列表响应。</li>
     * </ul>
     * </p>
     *
     * @return 排序权重值（越小越靠前）；未赋值时为 {@code null}
     */
    public Integer getOrderNum() { return orderNum; }

    /**
     * 设置排序权重
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null}（插入时由数据库默认值处理），不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC JSON 反序列化、MyBatis {@code EduCelebrationResult} 结果映射。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #orderNum} 字段）。</li>
     *     <li>下游交互：持久化至 {@code edu_celebration.order_num}，影响列表同提分值下的次级升序排列。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param orderNum 排序权重值，可为 {@code null}
     */
    public void setOrderNum(Integer orderNum) { this.orderNum = orderNum; }
}
