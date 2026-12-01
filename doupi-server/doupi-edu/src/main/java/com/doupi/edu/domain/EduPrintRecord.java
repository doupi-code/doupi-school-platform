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

    public Long getTemplatePaperCount() {
        return templatePaperCount;
    }

    public void setTemplatePaperCount(Long templatePaperCount) {
        this.templatePaperCount = templatePaperCount;
    }

    public Long getPreviewPaperCount() {
        return previewPaperCount;
    }

    public void setPreviewPaperCount(Long previewPaperCount) {
        this.previewPaperCount = previewPaperCount;
    }

    public String getSourceConversationId() {
        return sourceConversationId;
    }

    public void setSourceConversationId(String sourceConversationId) {
        this.sourceConversationId = sourceConversationId;
    }

    public String getSourceMessageId() {
        return sourceMessageId;
    }

    public void setSourceMessageId(String sourceMessageId) {
        this.sourceMessageId = sourceMessageId;
    }

    public Boolean getReprintConfirmed() {
        return reprintConfirmed;
    }

    public void setReprintConfirmed(Boolean reprintConfirmed) {
        this.reprintConfirmed = reprintConfirmed;
    }

    public Boolean getClearTeacher() {
        return clearTeacher;
    }

    public void setClearTeacher(Boolean clearTeacher) {
        this.clearTeacher = clearTeacher;
    }

    public String getStudentName() {
        return studentName;
    }

    public void setStudentName(String studentName) {
        this.studentName = studentName;
    }

    public String getTeacherName() {
        return teacherName;
    }

    public void setTeacherName(String teacherName) {
        this.teacherName = teacherName;
    }

    public String getPaperGoodsName() {
        return paperGoodsName;
    }

    public void setPaperGoodsName(String paperGoodsName) {
        this.paperGoodsName = paperGoodsName;
    }

    public String getOutNo() {
        return outNo;
    }

    public void setOutNo(String outNo) {
        this.outNo = outNo;
    }

    public Long getErrorCount() {
        return errorCount;
    }

    public void setErrorCount(Long errorCount) {
        this.errorCount = errorCount;
    }

    public String getErrorRemark() {
        return errorRemark;
    }

    public void setErrorRemark(String errorRemark) {
        this.errorRemark = errorRemark;
    }

    public Long getErrorOutId() {
        return errorOutId;
    }

    public void setErrorOutId(Long errorOutId) {
        this.errorOutId = errorOutId;
    }

    public String getErrorOutNo() {
        return errorOutNo;
    }

    public void setErrorOutNo(String errorOutNo) {
        this.errorOutNo = errorOutNo;
    }

    public void setPrintId(Long printId) 
    {
        this.printId = printId;
    }

    public Long getPrintId() 
    {
        return printId;
    }

    public void setPrintName(String printName) 
    {
        this.printName = printName;
    }

    public String getPrintName() 
    {
        return printName;
    }

    public void setPaperGoodsId(Long paperGoodsId) 
    {
        this.paperGoodsId = paperGoodsId;
    }

    public Long getPaperGoodsId() 
    {
        return paperGoodsId;
    }

    public void setPaperType(String paperType) 
    {
        this.paperType = paperType;
    }

    public String getPaperType() 
    {
        return paperType;
    }

    public void setPrintCount(Long printCount) 
    {
        this.printCount = printCount;
    }

    public Long getPrintCount() 
    {
        return printCount;
    }

    public void setTeacherId(Long teacherId) 
    {
        this.teacherId = teacherId;
    }

    public Long getTeacherId() 
    {
        return teacherId;
    }

    public void setOperator(String operator) 
    {
        this.operator = operator;
    }

    public String getOperator() 
    {
        return operator;
    }

    public void setPrintTime(Date printTime) 
    {
        this.printTime = printTime;
    }

    public Date getPrintTime() 
    {
        return printTime;
    }

    public void setStatus(String status) 
    {
        this.status = status;
    }

    public String getStatus() 
    {
        return status;
    }

    public void setOutId(Long outId) 
    {
        this.outId = outId;
    }

    public Long getOutId() 
    {
        return outId;
    }

    public void setDelFlag(String delFlag) 
    {
        this.delFlag = delFlag;
    }

    public String getDelFlag() 
    {
        return delFlag;
    }

    public Long getPageCount() 
    {
        return pageCount;
    }

    public void setPageCount(Long pageCount) 
    {
        this.pageCount = pageCount;
    }

    public String getPrintSide() 
    {
        return printSide;
    }

    public void setPrintSide(String printSide) 
    {
        this.printSide = printSide;
    }

    public Long getTotalPages() 
    {
        return totalPages;
    }

    public void setTotalPages(Long totalPages) 
    {
        this.totalPages = totalPages;
    }

    public String getAttachment() 
    {
        return attachment;
    }

    public void setAttachment(String attachment) 
    {
        this.attachment = attachment;
    }

    public String getResultImg() 
    {
        return resultImg;
    }

    public void setResultImg(String resultImg) 
    {
        this.resultImg = resultImg;
    }

    public String getGrade() 
    {
        return grade;
    }

    public void setGrade(String grade) 
    {
        this.grade = grade;
    }

    public Long getClassId() 
    {
        return classId;
    }

    public void setClassId(Long classId) 
    {
        this.classId = classId;
    }

    public String getClassName() 
    {
        return className;
    }

    public void setClassName(String className) 
    {
        this.className = className;
    }

    public String getColorCategory() {
        return colorCategory != null ? colorCategory : "黑白";
    }

    public void setColorCategory(String colorCategory) {
        if ("1".equals(colorCategory)) {
            this.colorCategory = "黑白";
        } else if ("2".equals(colorCategory)) {
            this.colorCategory = "彩色";
        } else {
            this.colorCategory = colorCategory;
        }
    }

    public String getPrintPurpose() {
        return printPurpose;
    }

    public void setPrintPurpose(String printPurpose) {
        this.printPurpose = printPurpose;
    }

    public String getPurpose() {
        return printPurpose;
    }

    public void setPurpose(String purpose) {
        if (this.printPurpose == null || this.printPurpose.isEmpty()) {
            this.printPurpose = purpose;
        }
    }

    @Override
    public String toString() {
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
