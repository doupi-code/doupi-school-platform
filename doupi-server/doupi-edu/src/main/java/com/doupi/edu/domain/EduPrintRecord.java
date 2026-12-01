package com.doupi.edu.domain;

import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import org.apache.commons.lang3.builder.ToStringBuilder;
import org.apache.commons.lang3.builder.ToStringStyle;
import com.doupi.common.annotation.Excel;
import com.doupi.common.core.domain.BaseEntity;

/**
 * 印刷登记领域实体对象（对应数据库主表 {@code edu_print_record}）
 * <p>
 * <b>所属分层</b>：Entity/Domain/DTO/VO（实体/领域模型层）<br>
 * <b>所属模块</b>：{@code doupi-edu}（校园教务文印管理模块）<br>
 * <b>核心职责</b>：映射文印登记主表 {@code edu_print_record} 的全量持久化字段，同时承载联表查询展示字段
 * （如申请教师姓名、纸张名称、关联出库单号、错误出库单号）以及非持久化请求控制标记（重印确认、显式清空教师），
 * 贯通文印登记的列表查询、新增/批量新增与耗材库存联动扣减、待印刷编辑重算库存、完成/作废状态流转、
 * 印刷错误损耗登记、微信聊天记录结构化导入去重、双 Sheet 台账导出及数据大屏多维统计分析等全链路场景。
 * </p>
 * <p>
 * <b>核心依赖</b>：
 * <ul>
 *     <li>基类：{@link BaseEntity}（提供 {@code createBy}、{@code createTime}、{@code updateBy}、{@code updateTime}、{@code remark} 及动态查询扩展参数 {@code params}）</li>
 *     <li>导出注解：{@link Excel}（声明通用 Excel 导出列元信息与字典转换规则）</li>
 *     <li>第三方库：Jackson {@link JsonFormat}（统一日期时间 JSON 序列化格式）、Apache Commons Lang3 {@link ToStringBuilder}/{@link ToStringStyle}（构建多行可读日志字符串）</li>
 * </ul>
 * </p>
 * <p>
 * <b>业务定位与适用场景</b>：
 * <ul>
 *     <li>作为 Controller 层请求体/查询条件接收对象与响应数据载体，服务于管理后台与小程序文印登记入口；</li>
 *     <li>作为 Service 层库存联动与事务编排对象，在新增/修改/作废/错误登记时驱动 {@code edu_stock_out} 耗材出库单创建与库存回退；</li>
 *     <li>作为 MyBatis 映射结果集与动态 SQL 参数对象，配合 {@code EduPrintRecordMapper.xml} 完成联表查询与报表聚合统计。</li>
 * </ul>
 * </p>
 *
 * <b>【调用总览】</b>
 * <ul>
 *     <li><b>上游调用方</b>：
 *         <ul>
 *             <li>{@code com.doupi.web.controller.edu.EduPrintRecordController}：处理 {@code /edu/record/list}、{@code /edu/record/export}、{@code /edu/record/{printId}}、{@code /edu/record/byOut/{outId}}、{@code POST /edu/record}、{@code POST /edu/record/batch}、{@code PUT /edu/record}、{@code PUT /edu/record/complete}、{@code PUT /edu/record/recordPrintError}、{@code GET /edu/record/report} 等接口的参数绑定与响应封装；</li>
 *             <li>{@code com.doupi.web.controller.screen.DoupiScreenController}：在 {@code /screen/data} 与 {@code /screen/stream} 中聚合教务文印指标、学科推断统计及最新文印流水；</li>
 *             <li>{@code com.doupi.edu.service.IEduPrintRecordService} / {@code EduPrintRecordServiceImpl}：执行文印登记校验、总耗纸计算、库存联动扣减/回退、微信导入去重锁与统计报表组装；</li>
 *             <li>{@code com.doupi.edu.service.IPrintLedgerExportService} / {@code PrintLedgerExportServiceImpl}：读取实体各业务字段生成「总览 + 明细」双 Sheet 文印台账 Excel；</li>
 *             <li>{@code com.doupi.edu.mapper.EduPrintRecordMapper}：作为持久层增删改查与聚合统计的入参及返回实体类型；</li>
 *             <li>单元测试：{@code EduPrintExtraPaperAndWechatImportTest}、{@code PrintLedgerExportServiceTest}。</li>
 *         </ul>
 *     </li>
 *     <li><b>下游依赖</b>：
 *         <ul>
 *             <li>继承 {@link BaseEntity} 通用实体基类；</li>
 *             <li>依赖 {@link Excel}、{@link JsonFormat}、{@link ToStringBuilder}、{@link ToStringStyle}；</li>
 *             <li>映射数据表：主表 {@code edu_print_record}；查询联表涉及 {@code sys_user}、{@code edu_teacher}、{@code edu_class}、{@code edu_goods}、{@code edu_stock_out}；微信导入并发防重涉及锁表 {@code edu_print_source_lock}。</li>
 *         </ul>
 *     </li>
 * </ul>
 *
 * @author doupi
 * @date 2026-09-25
 */
public class EduPrintRecord extends BaseEntity
{
    /** 序列化版本号，确保实体在跨节点缓存或远程传输反序列化时的版本兼容性 */
    private static final long serialVersionUID = 1L;

    /**
     * 印刷登记主键ID
     * <p>
     * 对应数据库字段：{@code edu_print_record.print_id}（自增主键）。<br>
     * 业务说明：唯一标识一条文印登记记录；小于等于系统配置 {@code edu.stock.baseline.maxPrintId}（默认 1110）的记录视为历史盘点基准锁定数据，禁止日常作废或删除。
     * </p>
     */
    private Long printId;

    /**
     * 印刷名称（资料/试卷标题）
     * <p>
     * 对应数据库字段：{@code edu_print_record.print_name}。<br>
     * 业务说明：标识本次印刷内容主题，同时用于列表模糊查询、出库单备注拼接及大屏按关键字推断所属学科。
     * </p>
     */
    @Excel(name = "印刷名称")
    private String printName;

    /**
     * 用纸物品ID
     * <p>
     * 对应数据库字段：{@code edu_print_record.paper_goods_id}（外键关联 {@code edu_goods.goods_id}）。<br>
     * 业务说明：指定本次印刷扣减库存的仓储纸张耗材；新增时若未传但指定了 {@code paperType}，Service 层会按名称/规格/分类自动匹配兜底。
     * </p>
     */
    @Excel(name = "用纸物品ID")
    private Long paperGoodsId;

    /**
     * 纸张类型/规格
     * <p>
     * 对应数据库字段：{@code edu_print_record.paper_type}。<br>
     * 常见取值：{@code 8K}、{@code 16K}、{@code A4}、{@code A3} 等；用于纸张型号分布统计、台账按规格汇总及自动匹配仓储用纸物品。
     * </p>
     */
    @Excel(name = "纸张类型")
    private String paperType;

    /**
     * 印刷份数
     * <p>
     * 对应数据库字段：{@code edu_print_record.print_count}。<br>
     * 取值约束：必填正整数（大于 0），参与正式印刷耗纸量计算（{@code printCount × 每份耗纸张数}）。
     * </p>
     */
    @Excel(name = "印刷份数")
    private Long printCount;

    /**
     * 每份页数/原稿张数
     * <p>
     * 对应数据库字段：{@code edu_print_record.page_count}。<br>
     * 取值约束：正整数，若为空或小于等于 0 时后端自动兜底为 {@code 1}，结合 {@code printSide} 换算每份实际用纸张数。
     * </p>
     */
    @Excel(name = "每份页数")
    private Long pageCount;

    /**
     * 印刷方式（单/双页标识）
     * <p>
     * 对应数据库字段：{@code edu_print_record.print_side}。<br>
     * 字典/枚举值：{@code "1"}=单页印刷（每份耗纸 {@code pageCount} 张），{@code "2"}=双页印刷（每份耗纸 {@code (pageCount + 1) / 2} 张）；缺省默认为 {@code "1"}。
     * </p>
     */
    @Excel(name = "印刷方式", readConverterExp = "1=单页印刷,2=双页印刷")
    private String printSide;

    /**
     * 颜色类别
     * <p>
     * 对应数据库字段：{@code edu_print_record.color_category}。<br>
     * 字典/枚举值：{@code "黑白"}（兼容旧编码入参 {@code "1"}）、{@code "彩色"}（兼容旧编码入参 {@code "2"}）；为空时默认按 {@code "黑白"} 处理。
     * </p>
     */
    @Excel(name = "颜色类别")
    private String colorCategory;

    /**
     * 印刷用途
     * <p>
     * 对应数据库字段：{@code edu_print_record.print_purpose}。<br>
     * 业务说明：记录印刷材料使用用途（如月考试卷、日常练习、会议材料等）；同时兼容旧端通过别名属性 {@code purpose} 读写。
     * </p>
     */
    @Excel(name = "用途")
    private String printPurpose;

    /**
     * 模板用纸张数（制版/模板额外耗纸）
     * <p>
     * 对应数据库字段：{@code edu_print_record.template_paper_count}。<br>
     * 业务规则：新规则新增登记时由后端强制设为 {@code 1} 张；历史旧规则记录保存为 {@code 0}（表示未计入额外用纸），编辑历史记录时保持原值 {@code 0} 不暗中补扣。
     * </p>
     */
    @Excel(name = "模板用纸(张)")
    private Long templatePaperCount;

    /**
     * 印刷预览用纸张数（试印/校对额外耗纸）
     * <p>
     * 对应数据库字段：{@code edu_print_record.preview_paper_count}。<br>
     * 业务规则：新规则新增登记时由后端强制设为 {@code 1} 张；历史旧规则记录保存为 {@code 0}（表示未计入额外用纸），编辑历史记录时保持原值 {@code 0} 不暗中补扣。
     * </p>
     */
    @Excel(name = "印刷预览用纸(张)")
    private Long previewPaperCount;

    /**
     * 消耗总纸张数
     * <p>
     * 对应数据库字段：{@code edu_print_record.total_pages}。<br>
     * 计算公式：{@code 正式用纸(printCount × 每份耗纸张数) + templatePaperCount + previewPaperCount}；
     * 该数值直接作为联动耗材出库单的扣减数量，不含后续单独登记的印刷错误损耗 {@code errorCount}。
     * </p>
     */
    @Excel(name = "总耗纸量(张)")
    private Long totalPages;

    /**
     * 原稿文件附件地址
     * <p>
     * 对应数据库字段：{@code edu_print_record.attachment}。<br>
     * 业务说明：保存印刷原稿下载路径，入库前由 Service 层规范化为 {@code https://doupi.cloud/profile/...} 或 {@code /profile/...}，并过滤未上传的本地相对路径；台账导出时渲染为可点击下载超链接。
     * </p>
     */
    @Excel(name = "原稿附件")
    private String attachment;

    /**
     * 印刷效果实物图地址
     * <p>
     * 对应数据库字段：{@code edu_print_record.result_img}。<br>
     * 业务说明：通常在调用「完成印刷」接口（{@code PUT /edu/record/complete}）时上传留存的印刷成品照片路径。
     * </p>
     */
    @Excel(name = "印刷效果图")
    private String resultImg;

    /**
     * 申请教师ID
     * <p>
     * 对应数据库字段：{@code edu_print_record.teacher_id}（关联 {@code sys_user.user_id} 或 {@code edu_teacher.teacher_id}）。<br>
     * 业务约束：与 {@code studentName} 至少填写一项；大于 0 视为有效教师ID，小于等于 0 时在新增/修改中被规范化为 {@code null}。
     * </p>
     */
    @Excel(name = "申请教师")
    private Long teacherId;

    /**
     * 申请学生姓名
     * <p>
     * 对应数据库字段：{@code edu_print_record.student_name}。<br>
     * 业务约束：直接文本填写，无需预先建立学生档案，最大长度不超过 100 字符，与 {@code teacherId} 至少填写一项；当未填写教师时作为出库领用人（格式 {@code "学生：" + studentName}）。
     * </p>
     */
    @Excel(name = "申请学生")
    private String studentName;

    /**
     * 年级
     * <p>
     * 对应数据库字段：{@code edu_print_record.grade}。<br>
     * 取值说明：如 {@code 高一}、{@code 高二}、{@code 高三}、{@code 全校通用} 等；新增时若为空会尝试从教师或班级档案自动补全；
     * 查询统计时通过 {@code COALESCE(NULLIF(r.grade, ''), u.grade, t.grade, c.grade)} 回退展示，检索 {@code 全校通用} 时同时匹配空值。
     * </p>
     */
    @Excel(name = "年级")
    private String grade;

    /**
     * 班级ID
     * <p>
     * 对应数据库字段：{@code edu_print_record.class_id}（关联 {@code edu_class.class_id}）。<br>
     * 业务说明：标识申请印刷资料所属班级；新增时若未填且教师档案存在任教班级列表，自动取首个班级ID补全。
     * </p>
     */
    @Excel(name = "班级ID")
    private Long classId;

    /**
     * 班级名称
     * <p>
     * 对应数据库字段：{@code edu_print_record.class_name}。<br>
     * 业务说明：持久化快照班级名称；联表查询时若本表为空则自动回退取 {@code edu_class.class_name}。
     * </p>
     */
    @Excel(name = "班级名称")
    private String className;

    /**
     * 文印经办人
     * <p>
     * 对应数据库字段：{@code edu_print_record.operator}。<br>
     * 业务说明：执行本次文印登记/打印的操作员姓名；新增时若未传则依次回退 {@code createBy} 与默认值 {@code "文印管理员"}，并同步写入关联耗材出库单。
     * </p>
     */
    @Excel(name = "经办人")
    private String operator;

    /**
     * 印刷时间
     * <p>
     * 对应数据库字段：{@code edu_print_record.print_time}。<br>
     * 格式说明：JSON 序列化及 Excel 导出统一采用 {@code yyyy-MM-dd HH:mm:ss}；新增时若为空自动填充当前时间，列表与台账明细默认按此字段降序排列。
     * </p>
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @Excel(name = "印刷时间", width = 30, dateFormat = "yyyy-MM-dd HH:mm:ss")
    private Date printTime;

    /**
     * 印刷登记状态
     * <p>
     * 对应数据库字段：{@code edu_print_record.status}。<br>
     * 字典/枚举值：
     * <ul>
     *     <li>{@code "0"}：待印刷（新增默认状态；此状态下修改纸张/份数/页数/单双面会自动作废旧出库单并重开新出库单同步库存）；</li>
     *     <li>{@code "1"}：已完成（印刷完成态，不改动库存）；</li>
     *     <li>{@code "2"}：已作废（同步作废关联出库单回退库存，并排除出统计报表、台账有效合计及微信导入去重范围）。</li>
     * </ul>
     * </p>
     */
    @Excel(name = "状态")
    private String status;

    /**
     * 关联耗材出库单ID
     * <p>
     * 对应数据库字段：{@code edu_print_record.out_id}（外键关联 {@code edu_stock_out.out_id}，对应出库类型 {@code out_type = '3'} 耗材出库）。<br>
     * 业务说明：由新增文印登记自动创建并回写，用于待印刷修改、作废及删除时的库存联动回退与追溯查询。
     * </p>
     */
    @Excel(name = "关联出库单ID")
    private Long outId;

    /**
     * 逻辑删除标志
     * <p>
     * 对应数据库字段：{@code edu_print_record.del_flag}。<br>
     * 字典/枚举值：{@code "0"}=存在/正常，{@code "2"}=已删除；列表查询与统计报表固定过滤 {@code del_flag = '0'}。
     * </p>
     */
    private String delFlag;

    /**
     * 申请教师姓名（联表扩展/展示字段，非 {@code edu_print_record} 持久化列）
     * <p>
     * 数据来源：查询 SQL 通过 {@code coalesce(u.nick_name, t.teacher_name)} 关联 {@code sys_user} 与 {@code edu_teacher} 计算得出；
     * 亦可用于前端展示、台账按教师聚合以及出库领用人名称回退。
     * </p>
     */
    @Excel(name = "申请教师姓名")
    private String teacherName;

    /**
     * 用纸物品名称（联表扩展/展示字段，非 {@code edu_print_record} 持久化列）
     * <p>
     * 数据来源：查询 SQL 左连接 {@code edu_goods} 映射 {@code g.goods_name}，用于列表展示与台账明细导出。
     * </p>
     */
    @Excel(name = "用纸物品名称")
    private String paperGoodsName;

    /**
     * 关联出库单号（联表扩展/查询字段，非 {@code edu_print_record} 持久化列）
     * <p>
     * 数据来源：查询 SQL 左连接 {@code edu_stock_out} 映射 {@code o.out_no}；同时支持在列表查询接口中按出库单号模糊筛选。
     * </p>
     */
    @Excel(name = "关联出库单号")
    private String outNo;

    /**
     * 印刷错误损耗张数
     * <p>
     * 对应数据库字段：{@code edu_print_record.error_count}。<br>
     * 业务说明：记录印刷过程中因卡纸、偏印等原因额外报废的纸张数（需大于 0），由 {@code PUT /edu/record/recordPrintError} 独立扣减库存并回写，不覆盖原 {@code totalPages}。
     * </p>
     */
    @Excel(name = "印刷错误张数")
    private Long errorCount;

    /**
     * 印刷错误说明
     * <p>
     * 对应数据库字段：{@code edu_print_record.error_remark}。<br>
     * 业务说明：记录印刷错误损耗的具体原因说明，并同步拼接至错误出库单备注中便于审计追溯。
     * </p>
     */
    @Excel(name = "印刷错误说明")
    private String errorRemark;

    /**
     * 错误损耗关联出库单ID
     * <p>
     * 对应数据库字段：{@code edu_print_record.error_out_id}（外键关联 {@code edu_stock_out.out_id}）。<br>
     * 业务说明：记录印刷错误损耗所生成的耗材出库单主键；多次修正错误张数时会先作废旧错误出库单回退库存再重开新单。
     * </p>
     */
    private Long errorOutId;

    /**
     * 错误损耗关联出库单号（联表扩展/展示字段，非 {@code edu_print_record} 持久化列）
     * <p>
     * 数据来源：查询 SQL 左连接 {@code edu_stock_out}（别名 {@code eo}）映射 {@code eo.out_no}。
     * </p>
     */
    @Excel(name = "错误出库单号")
    private String errorOutNo;

    /**
     * 来源微信导出会话ID
     * <p>
     * 对应数据库字段：{@code edu_print_record.source_conversation_id}。<br>
     * 业务说明：标识通过微信聊天导出记录解析导入的会话标识；用于统计各会话已登记次数，并在新增/批量新增事务中配合 {@code edu_print_source_lock} 加行级排他锁防止并发重复登记。
     * </p>
     */
    private String sourceConversationId;

    /**
     * 来源微信消息标识
     * <p>
     * 对应数据库字段：{@code edu_print_record.source_message_id}。<br>
     * 业务说明：标识触发本次印刷登记的具体微信消息 ID（支持逗号分隔的多消息集合及试卷/答案拆分时的 {@code #answer} 后缀），用于同会话下消息粒度的重复提交拦截。
     * </p>
     */
    private String sourceMessageId;

    /**
     * 是否已明确确认重印（非持久化请求控制字段，无对应数据库列）
     * <p>
     * 取值说明：{@code Boolean.TRUE} 表示用户在微信导入候选列表中显式点击了「选择重印」，后端 {@code assertSourceNotDuplicate} 将放行同来源消息的再次登记；
     * 为 {@code null} 或 {@code Boolean.FALSE} 时执行严格防重校验，防止重复扣减纸张库存。
     * </p>
     */
    private Boolean reprintConfirmed;

    /**
     * 是否显式清空申请教师（非持久化请求控制字段，无对应数据库列）
     * <p>
     * 取值说明：{@code Boolean.TRUE} 时配合 {@code EduPrintRecordMapper.xml} 中的动态更新分支 {@code teacher_id = null} 显式置空数据库中的申请教师字段；
     * 用于区分“前端未传 {@code teacherId}（部分更新保留原值）”与“用户主动清空教师改由学生申请”两种语义。
     * </p>
     */
    private Boolean clearTeacher;

    /**
     * 获取模板用纸张数
     * <p>
     * <b>业务逻辑</b>：直接返回当前文印登记记录的制版/模板额外用纸张数；新规则登记为 {@code 1}，历史旧规则记录为 {@code 0}。<br>
     * <b>事务与校验</b>：无事务（{@code @Transactional}）、无权限注解（{@code @PreAuthorize}）、无参数校验注解。<br>
     * <b>边界处理</b>：属性未赋值时返回 {@code null}，调用方（如台账导出与修改重算）需按 {@code 0L} 兜底处理；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl.updateEduPrintRecord}、{@code PrintLedgerExportServiceImpl.buildDetailsSheet}、本类 {@link #toString()} 及 Jackson 序列化；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：MyBatis 读取 {@code edu_print_record.template_paper_count} 注入后供上层计算正式用纸与总耗纸；</li>
     *     <li>返回流向：返回给服务层参与总耗纸重算或台账明细「模板用纸（张）」列渲染，以及 JSON 接口响应。</li>
     * </ul>
     *
     * @return 模板用纸张数，未设置时可能为 {@code null}
     */
    public Long getTemplatePaperCount() {
        return templatePaperCount;
    }

    /**
     * 设置模板用纸张数
     * <p>
     * <b>业务逻辑</b>：写入当前实体的模板用纸张数字段。新增业务中会被 {@code EduPrintRecordServiceImpl.doInsertEduPrintRecord} 强制覆写为 {@code 1L}，编辑时则保留数据库原值。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：允许传入 {@code null}（由持久层动态 SQL 决定是否写入）；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord/updateEduPrintRecord}、MyBatis ResultMap 映射、Jackson 反序列化及单元测试；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：写入后随 {@code EduPrintRecordMapper.insertEduPrintRecord/updateEduPrintRecord} 持久化至 {@code edu_print_record.template_paper_count}；</li>
     *     <li>返回流向：无返回值，直接更新当前实体内存状态。</li>
     * </ul>
     *
     * @param templatePaperCount 模板用纸张数（通常为 {@code 0} 或 {@code 1}，非负整数）
     */
    public void setTemplatePaperCount(Long templatePaperCount) {
        this.templatePaperCount = templatePaperCount;
    }

    /**
     * 获取印刷预览用纸张数
     * <p>
     * <b>业务逻辑</b>：返回当前文印登记记录的试印/预览额外用纸张数；新规则登记固定为 {@code 1}，历史旧规则记录为 {@code 0}。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：未赋值时返回 {@code null}，由下游消费方按 {@code 0L} 兜底；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl.updateEduPrintRecord}、{@code PrintLedgerExportServiceImpl.buildDetailsSheet}、本类 {@link #toString()} 及 Jackson 序列化；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：对应 {@code edu_print_record.preview_paper_count}；</li>
     *     <li>返回流向：返回给服务层参与修改重算或台账明细「预览用纸（张）」列渲染，以及 JSON 接口响应。</li>
     * </ul>
     *
     * @return 印刷预览用纸张数，未设置时可能为 {@code null}
     */
    public Long getPreviewPaperCount() {
        return previewPaperCount;
    }

    /**
     * 设置印刷预览用纸张数
     * <p>
     * <b>业务逻辑</b>：设置当前实体的印刷预览用纸张数；新增保存时后端强制置为 {@code 1L}，编辑时沿用库内原值防止历史数据被误补扣。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：允许传入 {@code null}；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord/updateEduPrintRecord}、MyBatis 结果映射、Jackson 反序列化及单元测试；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：持久化至 {@code edu_print_record.preview_paper_count}；</li>
     *     <li>返回流向：无返回值，更新实体内部状态。</li>
     * </ul>
     *
     * @param previewPaperCount 印刷预览用纸张数（通常为 {@code 0} 或 {@code 1}，非负整数）
     */
    public void setPreviewPaperCount(Long previewPaperCount) {
        this.previewPaperCount = previewPaperCount;
    }

    /**
     * 获取来源微信导出会话ID
     * <p>
     * <b>业务逻辑</b>：返回触发该条文印登记的微信导出会话唯一标识，用于同会话并发加锁、防重校验及会话已登记数量统计。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：非微信导入来源的常规登记返回 {@code null} 或空串，防重逻辑自动跳过；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordController}（经 {@code EduPrintRecordServiceImpl.lockSourceRegistration/assertSourceNotDuplicate/insertEduPrintRecordBatch/selectRegisteredConversationCounts}）、{@code EduPrintRecordMapper.xml} 动态条件；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：关联 {@code edu_print_record.source_conversation_id} 与并发锁表 {@code edu_print_source_lock}；</li>
     *     <li>返回流向：用于加锁键排序（防死锁）、重复提交判定及前端导出清单“是否已登记”状态汇总。</li>
     * </ul>
     *
     * @return 来源微信导出会话ID，非微信导入时为 {@code null}
     */
    public String getSourceConversationId() {
        return sourceConversationId;
    }

    /**
     * 设置来源微信导出会话ID
     * <p>
     * <b>业务逻辑</b>：绑定微信导出目录解析生成的会话 ID 至当前文印记录实体。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：允许传入 {@code null} 或空串；前后空白字符由 Service 层在使用时 {@code trim()} 处理；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code POST /edu/record} 与 {@code POST /edu/record/batch} 的 JSON 反序列化、MyBatis 结果映射及单元测试；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：写入 {@code edu_print_record.source_conversation_id}；</li>
     *     <li>返回流向：无返回值，更新实体内部状态。</li>
     * </ul>
     *
     * @param sourceConversationId 来源微信导出会话ID
     */
    public void setSourceConversationId(String sourceConversationId) {
        this.sourceConversationId = sourceConversationId;
    }

    /**
     * 获取来源微信消息标识
     * <p>
     * <b>业务逻辑</b>：返回微信会话中具体的消息标识字符串（支持逗号分隔多消息ID及答案拆分后缀 {@code #answer}），用于精细到消息粒度的防重校验。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：为空或 {@code null} 时不触发消息重复拦截；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl.lockSourceRegistration/assertSourceNotDuplicate/insertEduPrintRecordBatch}、{@code EduPrintRecordMapper.xml}、本类 {@link #toString()}；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：关联 {@code edu_print_record.source_message_id}；</li>
     *     <li>返回流向：传入 {@code sourceMessageTokensOverlap} 拆词比对，决定是否拦截重复登记并抛出业务异常。</li>
     * </ul>
     *
     * @return 来源微信消息标识，非微信导入时为 {@code null}
     */
    public String getSourceMessageId() {
        return sourceMessageId;
    }

    /**
     * 设置来源微信消息标识
     * <p>
     * <b>业务逻辑</b>：设置来源微信消息标识字段，用于持久化溯源及同批次试卷/答案拆分去重校验。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：允许 {@code null} 或空串；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：Jackson 请求反序列化、MyBatis ResultMap 映射及单元测试；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：持久化至 {@code edu_print_record.source_message_id}；</li>
     *     <li>返回流向：无返回值，更新实体内部状态。</li>
     * </ul>
     *
     * @param sourceMessageId 来源微信消息标识（可为单ID、逗号分隔多ID或带 {@code #answer} 后缀）
     */
    public void setSourceMessageId(String sourceMessageId) {
        this.sourceMessageId = sourceMessageId;
    }

    /**
     * 获取重印确认标记
     * <p>
     * <b>业务逻辑</b>：返回非持久化控制标志，指示用户是否已显式确认对同一微信消息执行“重印”。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：未传入时返回 {@code null}，Service 层严格通过 {@code Boolean.TRUE.equals(...)} 判真，确保空值安全且默认开启防重保护；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code POST /edu/record}、{@code POST /edu/record/batch} → {@code EduPrintRecordServiceImpl.assertSourceNotDuplicate}；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：非持久化字段，不读写数据库列；</li>
     *     <li>返回流向：控制是否跳过 {@code selectSourceRecordsForUpdate} 的重复来源校验。</li>
     * </ul>
     *
     * @return {@code Boolean.TRUE} 表示已显式确认重印；{@code Boolean.FALSE} 或 {@code null} 表示需执行防重拦截
     */
    public Boolean getReprintConfirmed() {
        return reprintConfirmed;
    }

    /**
     * 设置重印确认标记
     * <p>
     * <b>业务逻辑</b>：写入是否显式确认重印的控制标志，仅在前端用户主动点击“选择重印”时设置为 {@code true}。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：允许传入 {@code null}；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：前端重印请求 JSON 反序列化及 {@code EduPrintExtraPaperAndWechatImportTest} 单元测试；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：仅用于内存态业务校验，不持久化至数据库；</li>
     *     <li>返回流向：无返回值，更新实体内部控制标志。</li>
     * </ul>
     *
     * @param reprintConfirmed 是否明确确认重印（{@code true} 放行重复来源，{@code false}/{@code null} 阻止重复）
     */
    public void setReprintConfirmed(Boolean reprintConfirmed) {
        this.reprintConfirmed = reprintConfirmed;
    }

    /**
     * 获取显式清空申请教师标记
     * <p>
     * <b>业务逻辑</b>：返回编辑请求是否需要显式将数据库中的 {@code teacher_id} 置空为 {@code NULL} 的控制标志。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：未设置时返回 {@code null}，调用方以 {@code Boolean.TRUE.equals(...)} 安全判断；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code PUT /edu/record} → {@code EduPrintRecordServiceImpl.updateEduPrintRecord} → {@code EduPrintRecordMapper.updateEduPrintRecord}；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：在 {@code EduPrintRecordMapper.xml} 动态 {@code <choose>} 中触发 {@code teacher_id = null}；</li>
     *     <li>返回流向：决定编辑时申请人校验逻辑与 SQL 更新语句是否清空原教师外键。</li>
     * </ul>
     *
     * @return {@code Boolean.TRUE} 表示显式清空申请教师；其余值表示不主动清空
     */
    public Boolean getClearTeacher() {
        return clearTeacher;
    }

    /**
     * 设置显式清空申请教师标记
     * <p>
     * <b>业务逻辑</b>：标记本次更新需要显式置空 {@code teacher_id}；当编辑入参传入 {@code teacherId <= 0} 时，Service 层也会自动将其置为 {@code Boolean.TRUE}。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：允许传入 {@code null}；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：前端编辑请求 JSON 反序列化、{@code EduPrintRecordServiceImpl.updateEduPrintRecord} 及单元测试；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：仅驱动 {@code updateEduPrintRecord} 动态 SQL 分支，不对应独立数据库列；</li>
     *     <li>返回流向：无返回值，更新实体内部控制标志。</li>
     * </ul>
     *
     * @param clearTeacher 是否显式清空申请教师标记
     */
    public void setClearTeacher(Boolean clearTeacher) {
        this.clearTeacher = clearTeacher;
    }

    /**
     * 获取申请学生姓名
     * <p>
     * <b>业务逻辑</b>：返回申请本次印刷的学生姓名（直接手填文本），与申请教师至少存在其一。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：由教师申请时可能为 {@code null} 或空串 {@code ""}；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord/updateEduPrintRecord/recordPrintError}、{@code PrintLedgerExportServiceImpl}、{@code EduPrintRecordMapper.xml}；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：对应 {@code edu_print_record.student_name}；</li>
     *     <li>返回流向：参与申请人非空校验、出库领用人名称生成（{@code "学生：" + studentName}）、台账聚合展示及报表按教师/学生排行分组。</li>
     * </ul>
     *
     * @return 申请学生姓名，未填时为 {@code null} 或空字符串
     */
    public String getStudentName() {
        return studentName;
    }

    /**
     * 设置申请学生姓名
     * <p>
     * <b>业务逻辑</b>：设置申请学生姓名；Service 层保存前会执行去空格及 100 字符长度上限校验。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解（长度校验由 {@code EduPrintRecordServiceImpl.normalizeStudentName} 执行）。<br>
     * <b>边界处理</b>：允许传入 {@code null} 或空串；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：Controller 请求绑定、{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord/updateEduPrintRecord}、MyBatis 结果映射；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：持久化至 {@code edu_print_record.student_name}；</li>
     *     <li>返回流向：无返回值，更新实体内部状态。</li>
     * </ul>
     *
     * @param studentName 申请学生姓名（有效业务值长度不超过 100 字符）
     */
    public void setStudentName(String studentName) {
        this.studentName = studentName;
    }

    /**
     * 获取申请教师姓名（联表扩展字段）
     * <p>
     * <b>业务逻辑</b>：返回关联查询得到的教师姓名（优先取 {@code sys_user.nick_name}，其次取 {@code edu_teacher.teacher_name}），用于前端列表、大屏、台账导出及出库领用人展示。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：仅学生申请或未匹配到教师档案时返回 {@code null}；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code DoupiScreenController.buildScreenDataMap}、{@code EduPrintRecordServiceImpl}、{@code PrintLedgerExportServiceImpl.resolveTeacherKey/resolveTeacherDisplayName}；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：来源于 {@code EduPrintRecordMapper.xml} 联表 {@code sys_user}、{@code edu_teacher} 的只读别名列 {@code teacher_name}；</li>
     *     <li>返回流向：输出至前端表格、大屏最新流水、Excel 台账总览与明细以及关联出库单领用人字段。</li>
     * </ul>
     *
     * @return 申请教师姓名，可能为 {@code null}
     */
    public String getTeacherName() {
        return teacherName;
    }

    /**
     * 设置申请教师姓名（联表扩展字段）
     * <p>
     * <b>业务逻辑</b>：注入联表查询结果或测试构造的申请教师姓名，不直接回写 {@code edu_print_record} 表。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：允许传入 {@code null}；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：MyBatis {@code EduPrintRecordResult} 结果集映射、前端回传反序列化及单元测试；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：非持久化列，不写入主表；</li>
     *     <li>返回流向：无返回值，更新实体内部展示状态。</li>
     * </ul>
     *
     * @param teacherName 申请教师姓名
     */
    public void setTeacherName(String teacherName) {
        this.teacherName = teacherName;
    }

    /**
     * 获取用纸物品名称（联表扩展字段）
     * <p>
     * <b>业务逻辑</b>：返回关联仓储物资表 {@code edu_goods.goods_name} 查询得到的纸张耗材名称，用于界面与台账导出展示。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：未关联或物资记录缺失时返回 {@code null}，台账导出时兜底显示“名称缺失／待核实”；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code PrintLedgerExportServiceImpl.buildDetailsSheet}、管理后台/小程序列表 JSON 序列化；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：来源于 {@code EduPrintRecordMapper.xml} 左连接 {@code edu_goods} 的别名列 {@code paper_goods_name}；</li>
     *     <li>返回流向：输出至 Excel 明细「纸张名称」列及前端接口响应。</li>
     * </ul>
     *
     * @return 用纸物品名称，可能为 {@code null}
     */
    public String getPaperGoodsName() {
        return paperGoodsName;
    }

    /**
     * 设置用纸物品名称（联表扩展字段）
     * <p>
     * <b>业务逻辑</b>：设置联表映射得到的用纸物品名称，仅作展示与导出使用。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：允许传入 {@code null}；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：MyBatis 结果映射及 {@code PrintLedgerExportServiceTest} 单元测试；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：非持久化列，不写入 {@code edu_print_record}；</li>
     *     <li>返回流向：无返回值，更新实体展示属性。</li>
     * </ul>
     *
     * @param paperGoodsName 用纸物品名称
     */
    public void setPaperGoodsName(String paperGoodsName) {
        this.paperGoodsName = paperGoodsName;
    }

    /**
     * 获取关联出库单号（联表扩展字段）
     * <p>
     * <b>业务逻辑</b>：返回本次印刷联动生成的耗材出库单业务编号，用于列表展示及按出库单号模糊检索。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：未关联出库单或作为查询条件未传时返回 {@code null}；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code GET /edu/record/list} → {@code EduPrintRecordMapper.selectEduPrintRecordList} 动态条件 {@code o.out_no like ...} 及前端响应序列化；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：对应联表 {@code edu_stock_out.out_no}；</li>
     *     <li>返回流向：输出至前端列表展示或参与 SQL 过滤条件。</li>
     * </ul>
     *
     * @return 关联出库单号，可能为 {@code null}
     */
    public String getOutNo() {
        return outNo;
    }

    /**
     * 设置关联出库单号（联表扩展字段）
     * <p>
     * <b>业务逻辑</b>：注入联表查询的出库单号或绑定列表搜索条件中的出库单号关键字。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：允许传入 {@code null} 或空串；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：Spring MVC 查询参数绑定、MyBatis 结果映射；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：用于 {@code selectEduPrintRecordList} 的联表模糊过滤，不持久化至主表；</li>
     *     <li>返回流向：无返回值，更新实体属性。</li>
     * </ul>
     *
     * @param outNo 关联出库单号或检索关键字
     */
    public void setOutNo(String outNo) {
        this.outNo = outNo;
    }

    /**
     * 获取印刷错误损耗张数
     * <p>
     * <b>业务逻辑</b>：返回印刷过程中额外登记的报废/错误损耗纸张数，独立于正常登记耗纸 {@code totalPages}。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：未发生印刷错误时返回 {@code null} 或 {@code 0}，统计与台账计算均按 {@code 0L} 兜底；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code PUT /edu/record/recordPrintError} → {@code EduPrintRecordServiceImpl.recordPrintError}、{@code PrintLedgerExportServiceImpl.buildDetailsSheet}；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：对应 {@code edu_print_record.error_count}；</li>
     *     <li>返回流向：驱动错误出库单数量校验与库存扣减，并用于台账「错误损耗（张）」「合计耗纸（张）」列核算。</li>
     * </ul>
     *
     * @return 印刷错误损耗张数，未登记时为 {@code null} 或 {@code 0}
     */
    public Long getErrorCount() {
        return errorCount;
    }

    /**
     * 设置印刷错误损耗张数
     * <p>
     * <b>业务逻辑</b>：写入印刷错误损耗张数，供错误登记接口校验（需大于 0）并回写数据库。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解（大于 0 校验由 {@code EduPrintRecordServiceImpl.recordPrintError} 执行）。<br>
     * <b>边界处理</b>：允许传入 {@code null}；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code PUT /edu/record/recordPrintError} 请求反序列化、{@code EduPrintRecordServiceImpl.recordPrintError}、MyBatis 映射及单元测试；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：持久化至 {@code edu_print_record.error_count}；</li>
     *     <li>返回流向：无返回值，更新实体内部状态。</li>
     * </ul>
     *
     * @param errorCount 印刷错误损耗张数（提交错误登记时需为大于 0 的正整数）
     */
    public void setErrorCount(Long errorCount) {
        this.errorCount = errorCount;
    }

    /**
     * 获取印刷错误说明
     * <p>
     * <b>业务逻辑</b>：返回印刷错误损耗的具体原因说明文本。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：未填写时返回 {@code null} 或空串，Service 层自动兜底为空串 {@code ""}；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl.recordPrintError}、前端详情/列表 JSON 序列化；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：对应 {@code edu_print_record.error_remark}；</li>
     *     <li>返回流向：拼接写入错误损耗出库单备注并展示于前端台账。</li>
     * </ul>
     *
     * @return 印刷错误说明文本，可能为 {@code null}
     */
    public String getErrorRemark() {
        return errorRemark;
    }

    /**
     * 设置印刷错误说明
     * <p>
     * <b>业务逻辑</b>：写入本次印刷错误损耗的原因说明。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：允许传入 {@code null} 或空串；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code PUT /edu/record/recordPrintError} 反序列化、{@code EduPrintRecordServiceImpl.recordPrintError}、MyBatis 映射；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：持久化至 {@code edu_print_record.error_remark}；</li>
     *     <li>返回流向：无返回值，更新实体内部状态。</li>
     * </ul>
     *
     * @param errorRemark 印刷错误说明
     */
    public void setErrorRemark(String errorRemark) {
        this.errorRemark = errorRemark;
    }

    /**
     * 获取错误损耗关联出库单ID
     * <p>
     * <b>业务逻辑</b>：返回印刷错误损耗对应的耗材出库单主键，用于在再次修正错误数量时先作废旧错误出库单以回退库存。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：未登记过印刷错误时返回 {@code null}；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl.recordPrintError}；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：对应 {@code edu_print_record.error_out_id}，关联 {@code edu_stock_out.out_id}；</li>
     *     <li>返回流向：传递给 {@code stockOutService.cancelEduStockOut} 完成旧错误出库单作废回退。</li>
     * </ul>
     *
     * @return 错误损耗关联出库单ID，未产生错误出库时为 {@code null}
     */
    public Long getErrorOutId() {
        return errorOutId;
    }

    /**
     * 设置错误损耗关联出库单ID
     * <p>
     * <b>业务逻辑</b>：在生成新的错误损耗出库单后回写关联出库单主键。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：允许传入 {@code null}；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl.recordPrintError}、MyBatis 结果映射；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：持久化至 {@code edu_print_record.error_out_id}；</li>
     *     <li>返回流向：无返回值，更新实体内部状态。</li>
     * </ul>
     *
     * @param errorOutId 错误损耗关联出库单ID
     */
    public void setErrorOutId(Long errorOutId) {
        this.errorOutId = errorOutId;
    }

    /**
     * 获取错误损耗关联出库单号（联表扩展字段）
     * <p>
     * <b>业务逻辑</b>：返回联表查询得到的错误损耗出库单编号，供前端追溯展示与通用 Excel 导出使用。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：未关联错误出库单时返回 {@code null}；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：前端详情/列表接口序列化及 Excel 导出工具；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：来源于 {@code EduPrintRecordMapper.xml} 左连接 {@code edu_stock_out}（别名 {@code eo}）的 {@code eo.out_no}；</li>
     *     <li>返回流向：输出至 HTTP JSON 响应体或导出文件列。</li>
     * </ul>
     *
     * @return 错误损耗关联出库单号，可能为 {@code null}
     */
    public String getErrorOutNo() {
        return errorOutNo;
    }

    /**
     * 设置错误损耗关联出库单号（联表扩展字段）
     * <p>
     * <b>业务逻辑</b>：注入联表查询返回的错误损耗出库单号，不持久化至主表。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：允许传入 {@code null}；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：MyBatis {@code EduPrintRecordResult} 结果映射；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：非持久化列，不写入数据库；</li>
     *     <li>返回流向：无返回值，更新实体展示属性。</li>
     * </ul>
     *
     * @param errorOutNo 错误损耗关联出库单号
     */
    public void setErrorOutNo(String errorOutNo) {
        this.errorOutNo = errorOutNo;
    }

    /**
     * 设置印刷登记主键ID
     * <p>
     * <b>业务逻辑</b>：设置印刷登记主表主键；新增记录时由 MyBatis {@code useGeneratedKeys="true"} 自动回填数据库生成的自增 ID。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：允许传入 {@code null}（新增前为主键空状态）；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：MyBatis 主键回填与 ResultMap 映射、{@code EduPrintRecordServiceImpl.cancelEduPrintRecord/completeEduPrintRecordByPrintIds/cancelEduPrintRecordByPrintIds/recordPrintError}、Controller 请求反序列化；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：用于 {@code updateEduPrintRecord} 的 {@code WHERE print_id = #{printId}} 定位及列表精确查询；</li>
     *     <li>返回流向：无返回值，更新当前实体主键状态。</li>
     * </ul>
     *
     * @param printId 印刷登记主键ID
     */
    public void setPrintId(Long printId) 
    {
        this.printId = printId;
    }

    /**
     * 获取印刷登记主键ID
     * <p>
     * <b>业务逻辑</b>：返回印刷登记记录的唯一主键标识，用于修改定位、批次去重追踪、历史盘点基准锁定校验及大屏/台账排序。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：尚未持久化的新建实体返回 {@code null}；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord/assertSourceNotDuplicate/updateEduPrintRecord/recordPrintError/isHistoricalBaselinePrintRecord}、{@code DoupiScreenController}、{@code PrintLedgerExportServiceImpl}；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：对应 {@code edu_print_record.print_id}；</li>
     *     <li>返回流向：传入 Mapper 定位目标记录、写入大屏最新流水 {@code id} 字段或参与台账排序。</li>
     * </ul>
     *
     * @return 印刷登记主键ID，未持久化时为 {@code null}
     */
    public Long getPrintId() 
    {
        return printId;
    }

    /**
     * 设置印刷名称
     * <p>
     * <b>业务逻辑</b>：设置本次印刷资料或试卷的名称标题，亦用于列表与报表的模糊搜索条件绑定。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：允许传入 {@code null} 或空串；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：Controller 请求参数绑定/反序列化、MyBatis 映射及单元测试；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：写入 {@code edu_print_record.print_name} 或参与查询 {@code LIKE} 条件；</li>
     *     <li>返回流向：无返回值，更新实体内部状态。</li>
     * </ul>
     *
     * @param printName 印刷名称/资料标题
     */
    public void setPrintName(String printName) 
    {
        this.printName = printName;
    }

    /**
     * 获取印刷名称
     * <p>
     * <b>业务逻辑</b>：返回当前文印记录的资料名称，用于页面展示、关联出库单备注拼接、大屏学科关键词推断及台账明细导出。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：为空或 {@code null} 时，大屏按“综合资料”归类，台账导出兜底显示“名称缺失／待核实”；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl}、{@code DoupiScreenController.buildScreenDataMap}、{@code PrintLedgerExportServiceImpl.buildDetailsSheet}、{@code EduPrintRecordMapper.xml}；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：对应 {@code edu_print_record.print_name}；</li>
     *     <li>返回流向：拼接至 {@code StockOut.remark}、输出至大屏及台账明细「印刷名称」列。</li>
     * </ul>
     *
     * @return 印刷名称，可能为 {@code null}
     */
    public String getPrintName() 
    {
        return printName;
    }

    /**
     * 设置用纸物品ID
     * <p>
     * <b>业务逻辑</b>：指定本次印刷消耗的仓储物资主键；若前端未传但提供了 {@code paperType}，新增服务会自动检索 {@code edu_goods} 匹配并回填此字段。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：允许传入 {@code null}（触发后端自动匹配或抛出“必须选择用纸物品”异常）；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：Controller 请求反序列化、{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord/updateEduPrintRecord}、MyBatis 结果映射；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：持久化至 {@code edu_print_record.paper_goods_id}；</li>
     *     <li>返回流向：无返回值，更新实体用纸物品引用。</li>
     * </ul>
     *
     * @param paperGoodsId 用纸物品ID（关联 {@code edu_goods.goods_id}）
     */
    public void setPaperGoodsId(Long paperGoodsId) 
    {
        this.paperGoodsId = paperGoodsId;
    }

    /**
     * 获取用纸物品ID
     * <p>
     * <b>业务逻辑</b>：返回本次印刷关联的仓储纸张物品主键，用于实时查询库存余量、判断是否更换用纸以及创建耗材出库明细。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：未指定时返回 {@code null}；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord/updateEduPrintRecord/recordPrintError}、{@code EduPrintRecordMapper.xml}；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：传入 {@code stockGoodsMapper.selectEduGoodsByGoodsId} 校验库存，并写入 {@code StockOutItem.goodsId} 扣减 {@code edu_goods} 库存；</li>
     *     <li>返回流向：驱动仓储出库联动与列表精确筛选。</li>
     * </ul>
     *
     * @return 用纸物品ID，未设置时为 {@code null}
     */
    public Long getPaperGoodsId() 
    {
        return paperGoodsId;
    }

    /**
     * 设置纸张类型
     * <p>
     * <b>业务逻辑</b>：写入纸张规格类型（如 {@code 8K}、{@code 16K}、{@code A4}），既用于持久化记录，也用于报表与列表按规格筛选。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：允许传入 {@code null} 或空串；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：Controller 参数绑定、MyBatis 映射及单元测试；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：持久化至 {@code edu_print_record.paper_type}；</li>
     *     <li>返回流向：无返回值，更新实体内部状态。</li>
     * </ul>
     *
     * @param paperType 纸张类型/规格（如 {@code "8K"}、{@code "16K"}、{@code "A4"}）
     */
    public void setPaperType(String paperType) 
    {
        this.paperType = paperType;
    }

    /**
     * 获取纸张类型
     * <p>
     * <b>业务逻辑</b>：返回纸张规格类型，供后端自动匹配用纸物品、报表按纸张型号分组、台账区分 8K/16K/其他耗纸及大屏展示使用。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：为空或 {@code null} 时，报表归类为“未指定”，台账明细兜底显示“名称缺失／待核实”；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord}、{@code DoupiScreenController}、{@code PrintLedgerExportServiceImpl}、{@code EduPrintRecordMapper.xml}；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：对应 {@code edu_print_record.paper_type}；</li>
     *     <li>返回流向：参与台账总览分规格汇总、明细导出、大屏最新流水与仓储物品匹配。</li>
     * </ul>
     *
     * @return 纸张类型，可能为 {@code null}
     */
    public String getPaperType() 
    {
        return paperType;
    }

    /**
     * 设置印刷份数
     * <p>
     * <b>业务逻辑</b>：设置需要印刷的份数；新增与待印刷修改时会校验必须大于 0，否则抛出 {@code ServiceException}。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解（合法性校验在 Service 层完成）。<br>
     * <b>边界处理</b>：允许传入 {@code null}（编辑未改动该字段时沿用数据库旧值）；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：Controller 请求反序列化、{@code EduPrintRecordServiceImpl.updateEduPrintRecord}、MyBatis 结果映射及单元测试；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：持久化至 {@code edu_print_record.print_count}；</li>
     *     <li>返回流向：无返回值，更新实体内部状态。</li>
     * </ul>
     *
     * @param printCount 印刷份数（有效提交需大于 0）
     */
    public void setPrintCount(Long printCount) 
    {
        this.printCount = printCount;
    }

    /**
     * 获取印刷份数
     * <p>
     * <b>业务逻辑</b>：返回本次文印的份数，用于核算正式耗纸量（{@code printCount × 每份耗纸张数}）、出库单说明及台账/大屏统计。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：未赋值时返回 {@code null}，大屏与台账侧做空值兜底；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord/updateEduPrintRecord}、{@code DoupiScreenController}、{@code PrintLedgerExportServiceImpl}；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：对应 {@code edu_print_record.print_count}；</li>
     *     <li>返回流向：驱动总耗纸量计算与出库扣减数量核对。</li>
     * </ul>
     *
     * @return 印刷份数，可能为 {@code null}
     */
    public Long getPrintCount() 
    {
        return printCount;
    }

    /**
     * 设置申请教师ID
     * <p>
     * <b>业务逻辑</b>：绑定提交本次文印申请的教师主键；新增/修改时若传入小于等于 0 的无效值会被 Service 层置为 {@code null}。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：允许传入 {@code null}（纯学生申请或编辑清空教师场景）；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：Controller 请求反序列化、{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord/updateEduPrintRecord}、MyBatis 结果映射；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：持久化至 {@code edu_print_record.teacher_id}；</li>
     *     <li>返回流向：无返回值，更新实体申请教师引用。</li>
     * </ul>
     *
     * @param teacherId 申请教师ID（关联 {@code sys_user.user_id} 或 {@code edu_teacher.teacher_id}）
     */
    public void setTeacherId(Long teacherId) 
    {
        this.teacherId = teacherId;
    }

    /**
     * 获取申请教师ID
     * <p>
     * <b>业务逻辑</b>：返回申请教师主键，用于校验申请人非空、自动反查教师档案补全年级与首任班级、以及台账按教师聚合分组。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：仅学生申请时返回 {@code null}；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord/updateEduPrintRecord}、{@code PrintLedgerExportServiceImpl.resolveTeacherKey}、{@code EduPrintRecordMapper.xml}；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：调用 {@code eduTeacherMapper.selectEduTeacherByTeacherId} 查询 {@code edu_teacher}，并用于 SQL 联表与按教师筛选；</li>
     *     <li>返回流向：确定出库领用人、补全年级班级及生成台账教师维度键。</li>
     * </ul>
     *
     * @return 申请教师ID，未关联教师时为 {@code null}
     */
    public Long getTeacherId() 
    {
        return teacherId;
    }

    /**
     * 设置文印经办人
     * <p>
     * <b>业务逻辑</b>：设置执行本次印刷或登记的操作员姓名。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：允许传入 {@code null} 或空串（新增时后端自动回退为 {@code createBy} 或 {@code "文印管理员"}）；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：Controller 请求绑定、{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord}、MyBatis 映射；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：写入 {@code edu_print_record.operator}；</li>
     *     <li>返回流向：无返回值，更新实体经办人属性。</li>
     * </ul>
     *
     * @param operator 文印经办人姓名
     */
    public void setOperator(String operator) 
    {
        this.operator = operator;
    }

    /**
     * 获取文印经办人
     * <p>
     * <b>业务逻辑</b>：返回当前文印记录的经办人姓名，用于同步填充关联耗材出库单与错误损耗出库单的经办人字段，以及列表模糊查询。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：未设置时返回 {@code null}；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord/updateEduPrintRecord/recordPrintError}、{@code EduPrintRecordMapper.xml}；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：对应 {@code edu_print_record.operator}，并透传写入 {@code StockOut.operator}（{@code edu_stock_out}）；</li>
     *     <li>返回流向：传递给出库服务与前端接口响应。</li>
     * </ul>
     *
     * @return 文印经办人姓名，可能为 {@code null}
     */
    public String getOperator() 
    {
        return operator;
    }

    /**
     * 设置印刷时间
     * <p>
     * <b>业务逻辑</b>：写入本次文印任务的业务发生时间；新增时若未传由 Service 层自动填充当前系统时间。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：允许传入 {@code null}；JSON 反序列化格式遵循字段上的 {@code @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")}；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：Controller 请求反序列化、{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord}、MyBatis 结果映射及单元测试；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：持久化至 {@code edu_print_record.print_time}；</li>
     *     <li>返回流向：无返回值，更新实体时间字段。</li>
     * </ul>
     *
     * @param printTime 印刷时间
     */
    public void setPrintTime(Date printTime) 
    {
        this.printTime = printTime;
    }

    /**
     * 获取印刷时间
     * <p>
     * <b>业务逻辑</b>：返回本次印刷的业务时间，用于同步设置关联出库单出库时间及台账明细按时间倒序排列和日期单元格渲染。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：为空时台账导出将 {@code null} 时间记录排在末尾并渲染为空白单元格；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord/updateEduPrintRecord}、{@code PrintLedgerExportServiceImpl.buildDetailsSheet}、本类 {@link #toString()}；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：对应 {@code edu_print_record.print_time}，并透传给 {@code StockOut.outTime}；</li>
     *     <li>返回流向：输出至台账「打印时间」列、出库单时间及前端列表响应。</li>
     * </ul>
     *
     * @return 印刷时间，未设置时为 {@code null}
     */
    public Date getPrintTime() 
    {
        return printTime;
    }

    /**
     * 设置印刷登记状态
     * <p>
     * <b>业务逻辑</b>：设置印刷登记所处生命周期状态码（{@code "0"}=待印刷、{@code "1"}=已完成、{@code "2"}=已作废）。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：新增时为空由 Service 层默认置为 {@code "0"}；{@code PUT /edu/record/complete} 接口会强制设为 {@code "1"}；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordController.complete}、{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord/cancelEduPrintRecord/completeEduPrintRecordByPrintIds/cancelEduPrintRecordByPrintIds}、MyBatis 映射；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：持久化至 {@code edu_print_record.status}；</li>
     *     <li>返回流向：无返回值，更新实体状态码。</li>
     * </ul>
     *
     * @param status 状态码（{@code "0"} 待印刷 / {@code "1"} 已完成 / {@code "2"} 已作废）
     */
    public void setStatus(String status) 
    {
        this.status = status;
    }

    /**
     * 获取印刷登记状态
     * <p>
     * <b>业务逻辑</b>：返回当前文印记录的业务状态码，驱动编辑库存同步判定、防重复作废校验、错误登记拦截、微信去重过滤以及台账/大屏有效记录筛选。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：未设置时返回 {@code null}，业务判断均采用常量在前的 {@code "2".equals(getStatus())} 避免空指针；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl}（几乎所有核心方法）、{@code DoupiScreenController}、{@code PrintLedgerExportServiceImpl}、{@code EduPrintRecordMapper.xml}；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：对应 {@code edu_print_record.status}；</li>
     *     <li>返回流向：决定状态机流转分支、报表聚合口径与台账状态文本翻译。</li>
     * </ul>
     *
     * @return 状态码（{@code "0"}=待印刷，{@code "1"}=已完成，{@code "2"}=已作废），未设置时可能为 {@code null}
     */
    public String getStatus() 
    {
        return status;
    }

    /**
     * 设置关联耗材出库单ID
     * <p>
     * <b>业务逻辑</b>：在新增文印或待印刷修改重新生成耗材出库单后，回写关联的出库单主键至当前实体。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：允许传入 {@code null}；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord/updateEduPrintRecord}、MyBatis 映射及 Controller 查询参数绑定；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：持久化至 {@code edu_print_record.out_id}；</li>
     *     <li>返回流向：无返回值，更新实体关联出库单主键。</li>
     * </ul>
     *
     * @param outId 关联耗材出库单ID（{@code edu_stock_out.out_id}）
     */
    public void setOutId(Long outId) 
    {
        this.outId = outId;
    }

    /**
     * 获取关联耗材出库单ID
     * <p>
     * <b>业务逻辑</b>：返回本次印刷关联的耗材出库单主键，用于编辑重算、作废或删除时级联作废/删除对应出库单并回退纸张库存。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：历史无关联出库单的记录返回 {@code null}，联动逻辑自动跳过出库操作；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl.updateEduPrintRecord/cancelEduPrintRecord/cancelEduPrintRecordByPrintIds/deleteEduPrintRecordByPrintId}、{@code EduPrintRecordMapper.xml}；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：传递给 {@code stockOutService.cancelEduStockOut} / {@code deleteEduStockOutByOutId} 操作 {@code edu_stock_out} 与 {@code edu_goods}；</li>
     *     <li>返回流向：驱动仓储库存联动回退及按出库单反查。</li>
     * </ul>
     *
     * @return 关联耗材出库单ID，未关联时为 {@code null}
     */
    public Long getOutId() 
    {
        return outId;
    }

    /**
     * 设置逻辑删除标志
     * <p>
     * <b>业务逻辑</b>：设置记录的软删除状态标志（{@code "0"}=正常存在，{@code "2"}=已逻辑删除）；新增记录时后端显式置为 {@code "0"}。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：允许传入 {@code null}；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord}、MyBatis 结果映射；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：持久化至 {@code edu_print_record.del_flag}；</li>
     *     <li>返回流向：无返回值，更新实体删除标志位。</li>
     * </ul>
     *
     * @param delFlag 逻辑删除标志（{@code "0"}=正常，{@code "2"}=已删除）
     */
    public void setDelFlag(String delFlag) 
    {
        this.delFlag = delFlag;
    }

    /**
     * 获取逻辑删除标志
     * <p>
     * <b>业务逻辑</b>：返回当前记录的逻辑删除标志，用于微信导入防重校验与会话已登记统计时过滤已删除记录。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：未设置时返回 {@code null}，调用方采用 {@code "2".equals(getDelFlag())} 判空安全比对；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl.assertSourceNotDuplicate/selectRegisteredConversationCounts}、本类 {@link #toString()}；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：对应 {@code edu_print_record.del_flag}；</li>
     *     <li>返回流向：决定是否跳过逻辑已删除的历史单据。</li>
     * </ul>
     *
     * @return 逻辑删除标志（{@code "0"}=正常，{@code "2"}=已删除），可能为 {@code null}
     */
    public String getDelFlag() 
    {
        return delFlag;
    }

    /**
     * 获取每份页数
     * <p>
     * <b>业务逻辑</b>：返回原稿每份的页数，与 {@code printSide}（单/双页）配合换算每份实际耗纸张数，同时用于大屏与台账明细展示。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：为空或小于等于 0 时，Service 层与台账导出均默认按 {@code 1L} 兜底；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord/updateEduPrintRecord}、{@code DoupiScreenController}、{@code PrintLedgerExportServiceImpl}；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：对应 {@code edu_print_record.page_count}；</li>
     *     <li>返回流向：参与正式耗纸计算与台账「每份页数」列展示。</li>
     * </ul>
     *
     * @return 每份页数，未设置时为 {@code null}
     */
    public Long getPageCount() 
    {
        return pageCount;
    }

    /**
     * 设置每份页数
     * <p>
     * <b>业务逻辑</b>：设置单份印刷材料的原稿页数；可通过文档自动解析接口预填或由操作员手动录入。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：允许传入 {@code null}（新增时兜底为 {@code 1L}，编辑时沿用旧值）；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：Controller 请求反序列化、{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord/updateEduPrintRecord}、MyBatis 映射及单元测试；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：持久化至 {@code edu_print_record.page_count}；</li>
     *     <li>返回流向：无返回值，更新实体每份页数。</li>
     * </ul>
     *
     * @param pageCount 每份页数（建议为正整数）
     */
    public void setPageCount(Long pageCount) 
    {
        this.pageCount = pageCount;
    }

    /**
     * 获取印刷方式（单/双页标识）
     * <p>
     * <b>业务逻辑</b>：返回当前记录的单双面印刷标识（{@code "1"}=单页印刷、{@code "2"}=双页印刷），决定每份耗纸是 {@code pageCount} 还是向上取整 {@code (pageCount + 1) / 2}。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：未设置时返回 {@code null}，下游默认按单页印刷（{@code "1"}）处理；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord/updateEduPrintRecord}、{@code PrintLedgerExportServiceImpl.buildDetailsSheet}、{@code EduPrintRecordMapper.xml}；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：对应 {@code edu_print_record.print_side}；</li>
     *     <li>返回流向：参与耗纸换算、台账「单/双面」列文本翻译与列表筛选。</li>
     * </ul>
     *
     * @return 印刷方式码（{@code "1"}=单页印刷，{@code "2"}=双页印刷），可能为 {@code null}
     */
    public String getPrintSide() 
    {
        return printSide;
    }

    /**
     * 设置印刷方式（单/双页标识）
     * <p>
     * <b>业务逻辑</b>：设置单双面印刷标识码。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：允许传入 {@code null} 或空串（新增时自动兜底为 {@code "1"}）；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：Controller 参数绑定、{@code EduPrintRecordServiceImpl}、MyBatis 映射及单元测试；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：持久化至 {@code edu_print_record.print_side}；</li>
     *     <li>返回流向：无返回值，更新实体内部状态。</li>
     * </ul>
     *
     * @param printSide 印刷方式码（{@code "1"}=单页印刷，{@code "2"}=双页印刷）
     */
    public void setPrintSide(String printSide) 
    {
        this.printSide = printSide;
    }

    /**
     * 获取消耗总纸张数
     * <p>
     * <b>业务逻辑</b>：返回本次登记计算出的总耗纸张数（正式用纸 + 模板用纸 + 预览用纸），用于待印刷修改前后对比耗纸变化、台账明细汇总与大屏学科耗纸统计。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：未计算前可能为 {@code null}，大屏在为空时会回退按 {@code pageCount × printCount} 估算；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl.updateEduPrintRecord}、{@code DoupiScreenController.buildScreenDataMap}、{@code PrintLedgerExportServiceImpl.buildDetailsSheet}；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：对应 {@code edu_print_record.total_pages}；</li>
     *     <li>返回流向：决定是否触发出库单重开、输出至台账「登记耗纸（张）」并叠加 {@code errorCount} 得到「合计耗纸（张）」。</li>
     * </ul>
     *
     * @return 消耗总纸张数，未设置时为 {@code null}
     */
    public Long getTotalPages() 
    {
        return totalPages;
    }

    /**
     * 设置消耗总纸张数
     * <p>
     * <b>业务逻辑</b>：由后端根据份数、页数、单双面及模板/预览用纸公式精确计算后写入，防止客户端伪造耗纸数。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：允许传入 {@code null}；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord/updateEduPrintRecord}、MyBatis 映射及单元测试；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：持久化至 {@code edu_print_record.total_pages}；</li>
     *     <li>返回流向：无返回值，更新实体总耗纸量。</li>
     * </ul>
     *
     * @param totalPages 消耗总纸张数（非负整数）
     */
    public void setTotalPages(Long totalPages) 
    {
        this.totalPages = totalPages;
    }

    /**
     * 获取原稿文件附件地址
     * <p>
     * <b>业务逻辑</b>：返回原稿文件下载路径，供服务端存储前 URL 规范化以及双 Sheet 台账明细生成超链接单元格。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：未上传附件时返回 {@code null} 或空串；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord/updateEduPrintRecord}、{@code PrintLedgerExportServiceImpl.buildDetailsSheet}；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：对应 {@code edu_print_record.attachment}；</li>
     *     <li>返回流向：规范化后入库，或在导出台账「文件下载链接」列拼接 {@code https://doupi.cloud} 域名生成超链接。</li>
     * </ul>
     *
     * @return 原稿文件附件地址，可能为 {@code null}
     */
    public String getAttachment() 
    {
        return attachment;
    }

    /**
     * 设置原稿文件附件地址
     * <p>
     * <b>业务逻辑</b>：写入原稿文件 URL；入库前经 {@code normalizeAttachmentForStorage} 统一转换为本站 HTTPS 路径并剔除不可访问的本地相对路径。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：允许传入 {@code null} 或空串；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：Controller 请求反序列化、{@code EduPrintRecordServiceImpl}、MyBatis 映射及单元测试；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：持久化至 {@code edu_print_record.attachment}；</li>
     *     <li>返回流向：无返回值，更新实体附件字段。</li>
     * </ul>
     *
     * @param attachment 原稿文件附件路径或 URL
     */
    public void setAttachment(String attachment) 
    {
        this.attachment = attachment;
    }

    /**
     * 获取印刷效果实物图地址
     * <p>
     * <b>业务逻辑</b>：返回印刷完成验收时上传的成品效果图路径，供前端详情查看与留档追溯。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：未上传实物图时返回 {@code null}；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：前端详情/列表 JSON 序列化、本类 {@link #toString()}；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：对应 {@code edu_print_record.result_img}；</li>
     *     <li>返回流向：返回前端页面渲染预览图。</li>
     * </ul>
     *
     * @return 印刷效果实物图地址，可能为 {@code null}
     */
    public String getResultImg() 
    {
        return resultImg;
    }

    /**
     * 设置印刷效果实物图地址
     * <p>
     * <b>业务逻辑</b>：保存完成印刷环节上传的效果实物图 URL。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：允许传入 {@code null} 或空串；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code PUT /edu/record/complete} 与 {@code PUT /edu/record} 反序列化、MyBatis 映射；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：持久化至 {@code edu_print_record.result_img}；</li>
     *     <li>返回流向：无返回值，更新实体效果图路径。</li>
     * </ul>
     *
     * @param resultImg 印刷效果实物图路径或 URL
     */
    public void setResultImg(String resultImg) 
    {
        this.resultImg = resultImg;
    }

    /**
     * 获取年级
     * <p>
     * <b>业务逻辑</b>：返回本次印刷所属年级名称，用于年级维度统计筛选、大屏展示及台账导出。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：为空时在报表统计中归为“全校通用”，台账明细中兜底显示“名称缺失／待核实”；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl}、{@code DoupiScreenController}、{@code PrintLedgerExportServiceImpl}、{@code EduPrintRecordMapper.xml}；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：对应 {@code edu_print_record.grade}（查询时联表 {@code sys_user}/{@code edu_teacher}/{@code edu_class} 兜底补全）；</li>
     *     <li>返回流向：用于 SQL 按年级筛选、大屏最新流水及台账「年级」列输出。</li>
     * </ul>
     *
     * @return 年级名称（如 {@code "高三"}、{@code "全校通用"}），可能为 {@code null}
     */
    public String getGrade() 
    {
        return grade;
    }

    /**
     * 设置年级
     * <p>
     * <b>业务逻辑</b>：写入所属年级；新增或修改时若未传且存在关联教师或班级档案，Service 层会自动补全。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：允许传入 {@code null} 或空串；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：Controller 参数绑定、{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord/updateEduPrintRecord}、MyBatis 映射；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：持久化至 {@code edu_print_record.grade}；</li>
     *     <li>返回流向：无返回值，更新实体年级属性。</li>
     * </ul>
     *
     * @param grade 年级名称
     */
    public void setGrade(String grade) 
    {
        this.grade = grade;
    }

    /**
     * 获取班级ID
     * <p>
     * <b>业务逻辑</b>：返回所属班级主键，供新增/编辑时反查 {@code edu_class} 自动补全班级名称与年级，以及列表按班级精准筛选。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：通用资料或未指定班级时返回 {@code null}；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord/updateEduPrintRecord}、{@code EduPrintRecordMapper.xml}；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：对应 {@code edu_print_record.class_id}，调用 {@code eduClassMapper.selectEduClassByClassId} 关联 {@code edu_class}；</li>
     *     <li>返回流向：补全 {@code className}/{@code grade} 或作为列表查询条件。</li>
     * </ul>
     *
     * @return 班级ID，未关联班级时为 {@code null}
     */
    public Long getClassId() 
    {
        return classId;
    }

    /**
     * 设置班级ID
     * <p>
     * <b>业务逻辑</b>：绑定本次印刷关联的班级主键；新增时若未传会尝试从申请教师档案的首任班级自动推导填充。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：允许传入 {@code null}；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：Controller 参数绑定、{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord}、MyBatis 映射；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：持久化至 {@code edu_print_record.class_id}；</li>
     *     <li>返回流向：无返回值，更新实体班级引用。</li>
     * </ul>
     *
     * @param classId 班级ID（关联 {@code edu_class.class_id}）
     */
    public void setClassId(Long classId) 
    {
        this.classId = classId;
    }

    /**
     * 获取班级名称
     * <p>
     * <b>业务逻辑</b>：返回班级展示名称，用于列表模糊搜索、详情展示及双 Sheet 台账明细导出。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：未指定班级时返回 {@code null}，台账明细兜底显示“名称缺失／待核实”；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord/updateEduPrintRecord}、{@code PrintLedgerExportServiceImpl.buildDetailsSheet}、{@code EduPrintRecordMapper.xml}；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：对应 {@code edu_print_record.class_name}（查询时联表 {@code edu_class.class_name} 兜底）；</li>
     *     <li>返回流向：输出至台账「班级」列及前端接口响应。</li>
     * </ul>
     *
     * @return 班级名称，可能为 {@code null}
     */
    public String getClassName() 
    {
        return className;
    }

    /**
     * 设置班级名称
     * <p>
     * <b>业务逻辑</b>：写入班级名称快照；当仅传入 {@code classId} 时由 Service 层查询 {@code edu_class} 后自动填充。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：允许传入 {@code null} 或空串；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：Controller 参数绑定、{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord/updateEduPrintRecord}、MyBatis 映射及单元测试；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：持久化至 {@code edu_print_record.class_name}；</li>
     *     <li>返回流向：无返回值，更新实体班级名称。</li>
     * </ul>
     *
     * @param className 班级名称
     */
    public void setClassName(String className) 
    {
        this.className = className;
    }

    /**
     * 获取颜色类别（带默认值兜底）
     * <p>
     * <b>业务逻辑</b>：返回本次印刷的颜色类别；当内部字段 {@code colorCategory} 为 {@code null} 时，自动返回默认中文值 {@code "黑白"}，
     * 保证历史空值记录与未显式传参的新建对象在序列化、日志输出及业务判断时口径一致。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：空值安全，不会返回 {@code null}（若被显式设为空字符串 {@code ""} 则原样返回，由 Service 层 {@code StringUtils.isEmpty} 进一步兜底）；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord/updateEduPrintRecord}、{@code EduPrintRecordMapper.xml} 动态条件、本类 {@link #toString()} 及 Jackson 序列化；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：对应 {@code edu_print_record.color_category}；</li>
     *     <li>返回流向：供入库保存、SQL 筛选（兼容 {@code '1'/'2'} 与中文）及前端展示使用。</li>
     * </ul>
     *
     * @return 颜色类别（非 {@code null}，通常为 {@code "黑白"} 或 {@code "彩色"}，未设置时默认返回 {@code "黑白"}）
     */
    public String getColorCategory() {
        // 历史旧数据或新建未传颜色字段时统一回退为“黑白”，避免前端展示空值与统计口径分裂
        return colorCategory != null ? colorCategory : "黑白";
    }

    /**
     * 设置颜色类别（兼容旧版数字字典编码自动归一）
     * <p>
     * <b>业务逻辑</b>：
     * <ol>
     *     <li>若入参为旧版数字编码 {@code "1"}，自动规范化为中文 {@code "黑白"}；</li>
     *     <li>若入参为旧版数字编码 {@code "2"}，自动规范化为中文 {@code "彩色"}；</li>
     *     <li>其余值（包括已规范的 {@code "黑白"}、{@code "彩色"} 或 {@code null}）原样保存。</li>
     * </ol>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：采用常量在前的 {@code equals} 比对，传入 {@code null} 或未知自定义值均安全透传，不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：Controller 请求反序列化/查询参数绑定、{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord/updateEduPrintRecord}、MyBatis 结果映射；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：归一化后写入 {@code edu_print_record.color_category}；</li>
     *     <li>返回流向：无返回值，更新实体颜色类别属性。</li>
     * </ul>
     *
     * @param colorCategory 颜色类别（支持 {@code "1"} / {@code "黑白"}、{@code "2"} / {@code "彩色"} 或其他值）
     */
    public void setColorCategory(String colorCategory) {
        // 兼容旧版小程序/管理端传递字典数字码（1=黑白、2=彩色）与新版直接传递中文文本的两种入参格式，统一落库为中文
        if ("1".equals(colorCategory)) {
            this.colorCategory = "黑白";
        } else if ("2".equals(colorCategory)) {
            this.colorCategory = "彩色";
        } else {
            this.colorCategory = colorCategory;
        }
    }

    /**
     * 获取印刷用途
     * <p>
     * <b>业务逻辑</b>：返回本次文印任务的用途说明，用于页面展示、列表模糊查询与 Excel 导出。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：未填写时返回 {@code null}；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduPrintRecordMapper.xml}（列表模糊过滤与插入/更新）、本类 {@link #toString()} 及 Jackson 序列化；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：对应 {@code edu_print_record.print_purpose}；</li>
     *     <li>返回流向：输出至前端展示或参与 SQL 查询。</li>
     * </ul>
     *
     * @return 印刷用途说明，可能为 {@code null}
     */
    public String getPrintPurpose() {
        return printPurpose;
    }

    /**
     * 设置印刷用途
     * <p>
     * <b>业务逻辑</b>：直接写入标准印刷用途字段 {@code printPurpose}，优先级高于兼容别名方法 {@link #setPurpose(String)}。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：允许传入 {@code null} 或空串；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：Controller 请求绑定/反序列化、MyBatis {@code EduPrintRecordResult} 映射；</li>
     *     <li>内部依赖：无；</li>
     *     <li>下游交互：持久化至 {@code edu_print_record.print_purpose}；</li>
     *     <li>返回流向：无返回值，更新实体印刷用途属性。</li>
     * </ul>
     *
     * @param printPurpose 印刷用途说明
     */
    public void setPrintPurpose(String printPurpose) {
        this.printPurpose = printPurpose;
    }

    /**
     * 获取印刷用途（旧版字段名 {@code purpose} 兼容别名 Getter）
     * <p>
     * <b>业务逻辑</b>：作为 {@code printPurpose} 的 JSON 序列化只读别名，直接委托返回 {@code printPurpose} 字段值，
     * 以保持依赖旧字段名 {@code purpose} 的历史前端或小程序调用方读取兼容。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：未填写时返回 {@code null}；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：Jackson 响应序列化（在 JSON 输出中同步提供 {@code purpose} 字段）及历史调用方；</li>
     *     <li>内部依赖：读取本类 {@code printPurpose} 字段；</li>
     *     <li>下游交互：间接映射 {@code edu_print_record.print_purpose}；</li>
     *     <li>返回流向：返回给前端 JSON 响应或直接调用方。</li>
     * </ul>
     *
     * @return 印刷用途说明（与 {@link #getPrintPurpose()} 一致），可能为 {@code null}
     */
    public String getPurpose() {
        // 为兼容旧版调用方按 purpose 读取用途，直接映射至标准字段 printPurpose
        return printPurpose;
    }

    /**
     * 设置印刷用途（旧版字段名 {@code purpose} 兼容别名 Setter）
     * <p>
     * <b>业务逻辑</b>：仅在标准字段 {@code printPurpose} 当前为 {@code null} 或空字符串时，才将兼容别名 {@code purpose} 的值回填到 {@code printPurpose}，
     * 避免同一个请求 JSON 同时携带 {@code printPurpose} 与 {@code purpose} 时因字段反序列化顺序导致旧字段覆盖新字段。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：若 {@code printPurpose} 已有非空值则静默忽略本次写入；传入 {@code null} 安全无异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：Jackson 请求体反序列化及 Spring MVC 表单参数绑定（当调用方使用旧参数名 {@code purpose} 传参时触发）；</li>
     *     <li>内部依赖：读取并按条件写入本类 {@code printPurpose} 字段；</li>
     *     <li>下游交互：最终随 {@code printPurpose} 持久化至 {@code edu_print_record.print_purpose}；</li>
     *     <li>返回流向：无返回值，按条件更新实体印刷用途属性。</li>
     * </ul>
     *
     * @param purpose 旧版兼容参数名传入的印刷用途说明
     */
    public void setPurpose(String purpose) {
        // 保护标准字段 printPurpose 优先级：仅当尚未设置有效 printPurpose 时才接受旧别名 purpose 写入
        if (this.printPurpose == null || this.printPurpose.isEmpty()) {
            this.printPurpose = purpose;
        }
    }

    /**
     * 构建当前文印登记实体的多行可读调试字符串
     * <p>
     * <b>业务逻辑</b>：基于 Apache Commons Lang3 {@link ToStringBuilder} 与 {@link ToStringStyle#MULTI_LINE_STYLE}，
     * 依次拼接本实体核心业务字段及继承自 {@link BaseEntity} 的审计字段（创建人/时间、更新人/时间、备注），
     * 便于排查日志、审计追踪与单元测试失败诊断。<br>
     * <b>事务与校验</b>：无事务、无权限注解、无参数校验注解。<br>
     * <b>边界处理</b>：空字段由 {@code ToStringBuilder} 安全格式化为 {@code <null>}；{@code colorCategory} 通过 {@link #getColorCategory()} 获取默认兜底值；不抛出异常。
     * </p>
     *
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：框架操作日志切面、调试日志打印及异常排查输出；</li>
     *     <li>内部依赖：调用本类各业务 Getter 及父类 {@link BaseEntity} 的 {@code getRemark}/{@code getCreateBy}/{@code getCreateTime}/{@code getUpdateBy}/{@code getUpdateTime}，以及 {@link ToStringBuilder}；</li>
     *     <li>下游交互：纯内存字符串构建，无数据库或外部接口调用；</li>
     *     <li>返回流向：返回格式化字符串供日志系统或控制台打印。</li>
     * </ul>
     *
     * @return 多行键值对格式的实体详情字符串
     */
    @Override
    public String toString() {
        // 统一使用 MULTI_LINE_STYLE 输出核心持久化与基类审计字段，便于排查文印登记与出库联动问题
        return new ToStringBuilder(this,ToStringStyle.MULTI_LINE_STYLE)
            .append("printId", getPrintId())
            .append("printName", getPrintName())
            .append("paperGoodsId", getPaperGoodsId())
            .append("paperType", getPaperType())
            .append("printCount", getPrintCount())
            .append("pageCount", getPageCount())
            .append("printSide", getPrintSide())
            .append("colorCategory", getColorCategory())
            .append("printPurpose", getPrintPurpose())
            .append("templatePaperCount", getTemplatePaperCount())
            .append("previewPaperCount", getPreviewPaperCount())
            .append("totalPages", getTotalPages())
            .append("attachment", getAttachment())
            .append("resultImg", getResultImg())
            .append("teacherId", getTeacherId())
            .append("studentName", getStudentName())
            .append("grade", getGrade())
            .append("classId", getClassId())
            .append("className", getClassName())
            .append("operator", getOperator())
            .append("printTime", getPrintTime())
            .append("remark", getRemark())
            .append("status", getStatus())
            .append("outId", getOutId())
            .append("sourceConversationId", getSourceConversationId())
            .append("sourceMessageId", getSourceMessageId())
            .append("createBy", getCreateBy())
            .append("createTime", getCreateTime())
            .append("updateBy", getUpdateBy())
            .append("updateTime", getUpdateTime())
            .append("delFlag", getDelFlag())
            .toString();
    }
}
