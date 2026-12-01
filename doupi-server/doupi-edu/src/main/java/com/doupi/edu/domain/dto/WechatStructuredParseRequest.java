package com.doupi.edu.domain.dto;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 微信导出目录结构化消息解析请求 DTO
 *
 * <p>【所属分层】Entity/Domain/DTO/VO（请求数据传输对象）</p>
 * <p>【所属模块】doupi-edu（教务与文印管理模块）</p>
 * <p>【核心职责与功能定位】
 * 承载前端从微信聊天记录导出目录（如 {@code messages.js} 解析后的结构化数据）提交到后端的聊天会话、
 * 单条消息及可选日期筛选条件，供后端按会话独立解析文印需求、提取待打印材料与附件路径、
 * 自动匹配教师档案并校验历史已登记/疑似重复记录。
 * </p>
 * <p>【依赖的核心组件与第三方库】
 * <ul>
 *   <li>JDK 标准库：{@link Serializable}、{@link List}、{@link ArrayList}</li>
 *   <li>Spring MVC + Jackson：通过 {@code @RequestBody} 将前端提交的 JSON 载荷反序列化为本 DTO 实例</li>
 * </ul>
 * </p>
 * <p>【业务定位与适用场景】
 * 适用于校园文印室工作人员导入微信导出目录进行批量印刷登记预填的场景；
 * 同时兼容两种输入结构：优先推荐按会话分组的 {@code conversations}，同时兼容扁平化的 {@code messages}
 * （解析器会自动按 {@code conversationId}/{@code exportConversationId} 归组后独立解析，防止不同联系人消息串扰）。
 * </p>
 * <p>【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>{@code com.doupi.web.controller.edu.EduPrintRecordController#structuredParse(WechatStructuredParseRequest)}
 *           （接口 {@code POST /edu/record/structured-parse}，权限 {@code @PreAuthorize("@ss.hasPermi('edu:record:add')")}）</li>
 *       <li>{@code com.doupi.edu.service.IEduOcrService#parseStructuredMessages(WechatStructuredParseRequest)}</li>
 *       <li>{@code com.doupi.edu.service.impl.EduOcrServiceImpl#parseStructuredMessages(WechatStructuredParseRequest)}</li>
 *       <li>{@code com.doupi.edu.service.impl.ocr.WechatExportStructuredParser#parse(WechatStructuredParseRequest)}
 *           及 {@code normalizeConversations(WechatStructuredParseRequest)}</li>
 *       <li>{@code com.doupi.edu.EduPrintExtraPaperAndWechatImportTest}（单元与集成验收测试构造入参）</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖与数据流向：
 *     <ul>
 *       <li>内部结构：组合静态内部类 {@link ConversationItem}、{@link MessageItem}、{@link ContentData}，无外部业务类依赖。</li>
 *       <li>解析转换：经 {@code WechatExportStructuredParser#parse} 与 {@code ChatPrefillParser#parse} 解析为 {@code EduPrintOcrResult}。</li>
 *       <li>下游库表交互（由 {@code EduOcrServiceImpl} 驱动）：调用 {@code EduTeacherMapper#selectEduTeacherList} 查询
 *           {@code sys_user}/{@code sys_dept}/{@code sys_user_role}/{@code sys_role} 匹配教师档案；调用
 *           {@code EduPrintRecordMapper#selectEduPrintRecordList} 查询 {@code edu_print_record} 校验是否已登记或疑似重复。</li>
 *     </ul>
 *   </li>
 * </ul>
 * </p>
 */
public class WechatStructuredParseRequest implements Serializable
{
    /** Java 序列化版本 UID（无对应数据库字段），用于保障跨 JVM/缓存反序列化兼容性 */
    private static final long serialVersionUID = 1L;

    /**
     * 按会话分组的结构化消息列表（推荐主入口）。
     * <p>对应数据库字段：无直接映射（其元素内 {@code conversationId} 衍生映射至 {@code edu_print_record.source_conversation_id}）。</p>
     * <p>默认值：初始化为空 {@link ArrayList}，避免未传该字段时触发空指针；解析时与 {@link #messages} 归组结果合并处理。</p>
     */
    private List<ConversationItem> conversations = new ArrayList<>();

    /**
     * 兼容扁平化消息列表（按 conversationId / exportConversationId 自动归组后独立解析）。
     * <p>对应数据库字段：无直接映射（用于兼容未提前按会话分组的旧导出格式或测试数据）。</p>
     * <p>归组规则：若消息未提供会话 ID，则由解析器兜底归入 {@code "default-conv"} 会话。</p>
     */
    private List<MessageItem> messages = new ArrayList<>();

    /**
     * 可选起始日期（YYYY-MM-DD，含当日）。
     * <p>对应数据库字段：无直接映射（仅用于解析阶段的日期窗口过滤）。</p>
     * <p>取值约束：支持 {@code yyyy-MM-dd} 及 {@code yyyy/MM/dd}、{@code yyyy年MM月dd日} 等前缀格式；为空或空白时不限制起始日期。</p>
     */
    private String startDate;

    /**
     * 可选结束日期（YYYY-MM-DD，含当日）。
     * <p>对应数据库字段：无直接映射（仅用于解析阶段的日期窗口过滤）。</p>
     * <p>取值约束：支持 {@code yyyy-MM-dd} 及 {@code yyyy/MM/dd}、{@code yyyy年MM月dd日} 等前缀格式；为空或空白时不限制结束日期。</p>
     */
    private String endDate;

    /**
     * 获取按会话分组的结构化消息列表。
     *
     * <p>核心逻辑：直接返回当前请求对象持有的会话分组集合，供解析器逐会话独立提取打印任务。</p>
     * <p>事务/权限/校验：DTO 访问器不涉及事务、权限校验与参数注解校验（上层入口 {@code POST /edu/record/structured-parse} 校验 {@code edu:record:add} 权限）。</p>
     * <p>边界与异常：无主动抛出异常；若调用方显式写入 {@code null}，下游 {@code normalizeConversations} 会先判空再遍历，确保空安全。</p>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
     *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}
     *       → {@code WechatExportStructuredParser#normalizeConversations}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无直接库表交互；返回值汇总至规范化会话列表后，后续经 {@code EduOcrServiceImpl} 查询 {@code edu_print_record} 与教师档案表</li>
     *   <li>返回流向：返回至 {@code WechatExportStructuredParser#normalizeConversations} 合并为待解析会话列表</li>
     * </ul>
     * </p>
     *
     * @return 按会话分组的 {@link ConversationItem} 列表，默认为空列表，若外部显式置空可能返回 {@code null}
     */
    public List<ConversationItem> getConversations()
    {
        return conversations;
    }

    /**
     * 设置按会话分组的结构化消息列表。
     *
     * <p>核心逻辑：将反序列化或测试构造的会话列表写入当前请求 DTO。</p>
     * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
     * <p>边界与异常：无主动抛出异常；允许传入 {@code null} 或空列表，DTO 本身非线程安全，按单次 HTTP 请求隔离使用。</p>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：Spring MVC Jackson 反序列化（{@code POST /edu/record/structured-parse}）、{@code EduPrintExtraPaperAndWechatImportTest}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：无返回值，状态保存在当前实例供后续 {@link #getConversations()} 读取</li>
     * </ul>
     * </p>
     *
     * @param conversations 按会话分组的 {@link ConversationItem} 列表，可为空列表或 {@code null}
     */
    public void setConversations(List<ConversationItem> conversations)
    {
        this.conversations = conversations;
    }

    /**
     * 获取兼容扁平化消息列表。
     *
     * <p>核心逻辑：返回未提前按会话分组的扁平消息列表，供解析器在 {@code normalizeConversations} 中按会话 ID 自动归组。</p>
     * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
     * <p>边界与异常：无主动抛出异常；返回 {@code null} 或空列表时，解析器会直接跳过扁平消息归组分支。</p>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
     *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}
     *       → {@code WechatExportStructuredParser#normalizeConversations}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无直接库表交互</li>
     *   <li>返回流向：返回至 {@code WechatExportStructuredParser#normalizeConversations} 按 {@code conversationId}/{@code exportConversationId} 归组为 {@link ConversationItem}</li>
     * </ul>
     * </p>
     *
     * @return 扁平化的 {@link MessageItem} 列表，默认为空列表，外部显式置空时可能为 {@code null}
     */
    public List<MessageItem> getMessages()
    {
        return messages;
    }

    /**
     * 设置兼容扁平化消息列表。
     *
     * <p>核心逻辑：写入未分组的扁平消息集合，兼容历史接口格式或简化调用。</p>
     * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
     * <p>边界与异常：无主动抛出异常；允许传入 {@code null} 或包含 {@code null} 元素的列表（下游归组时会过滤 {@code null} 项）。</p>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：Spring MVC Jackson 反序列化（{@code POST /edu/record/structured-parse}）、{@code EduPrintExtraPaperAndWechatImportTest}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：无返回值，状态保存在当前实例供 {@link #getMessages()} 读取</li>
     * </ul>
     * </p>
     *
     * @param messages 扁平化 {@link MessageItem} 列表，可为空或 {@code null}
     */
    public void setMessages(List<MessageItem> messages)
    {
        this.messages = messages;
    }

    /**
     * 获取可选起始日期筛选条件（含当日）。
     *
     * <p>核心逻辑：返回请求携带的起始日期字符串，解析器将其解析为 {@code LocalDate} 并过滤早于该日期的消息。</p>
     * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
     * <p>边界与异常：无主动抛出异常；返回 {@code null}、空白或无法解析的日期字符串时，下游 {@code parseLocalDate} 返回 {@code null}，表示不启用起始日期下界过滤。</p>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
     *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无直接库表交互</li>
     *   <li>返回流向：传入 {@code WechatExportStructuredParser#parseLocalDate} 转为 {@code startFilter} 控制消息过滤窗口</li>
     * </ul>
     * </p>
     *
     * @return 起始日期字符串（推荐 {@code YYYY-MM-DD}），未指定时为 {@code null}
     */
    public String getStartDate()
    {
        return startDate;
    }

    /**
     * 设置可选起始日期筛选条件（含当日）。
     *
     * <p>核心逻辑：写入日期过滤窗口的左边界（闭区间）。</p>
     * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
     * <p>边界与异常：无主动抛出异常；传入 {@code null} 或空串代表不限起始日期，若晚于 {@code endDate} 则可能导致过滤后无候选任务。</p>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：Spring MVC Jackson 反序列化（{@code POST /edu/record/structured-parse}）、{@code EduPrintExtraPaperAndWechatImportTest}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：无返回值，状态供 {@link #getStartDate()} 读取</li>
     * </ul>
     * </p>
     *
     * @param startDate 起始日期字符串（如 {@code "2026-10-01"}），允许为 {@code null}
     */
    public void setStartDate(String startDate)
    {
        this.startDate = startDate;
    }

    /**
     * 获取可选结束日期筛选条件（含当日）。
     *
     * <p>核心逻辑：返回请求携带的结束日期字符串，解析器将其解析为 {@code LocalDate} 并过滤晚于该日期的消息。</p>
     * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
     * <p>边界与异常：无主动抛出异常；返回 {@code null}、空白或非法格式时，下游 {@code parseLocalDate} 返回 {@code null}，表示不启用结束日期上界过滤。</p>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
     *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无直接库表交互</li>
     *   <li>返回流向：传入 {@code WechatExportStructuredParser#parseLocalDate} 转为 {@code endFilter} 控制消息过滤窗口</li>
     * </ul>
     * </p>
     *
     * @return 结束日期字符串（推荐 {@code YYYY-MM-DD}），未指定时为 {@code null}
     */
    public String getEndDate()
    {
        return endDate;
    }

    /**
     * 设置可选结束日期筛选条件（含当日）。
     *
     * <p>核心逻辑：写入日期过滤窗口的右边界（闭区间）。</p>
     * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
     * <p>边界与异常：无主动抛出异常；传入 {@code null} 或空串代表不限结束日期。</p>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：Spring MVC Jackson 反序列化（{@code POST /edu/record/structured-parse}）、{@code EduPrintExtraPaperAndWechatImportTest}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：无返回值，状态供 {@link #getEndDate()} 读取</li>
     * </ul>
     * </p>
     *
     * @param endDate 结束日期字符串（如 {@code "2026-10-07"}），允许为 {@code null}
     */
    public void setEndDate(String endDate)
    {
        this.endDate = endDate;
    }

    /**
     * 单个微信导出会话分组节点 DTO
     *
     * <p>【所属分层】Entity/Domain/DTO/VO（静态内部请求 DTO）</p>
     * <p>【所属模块】doupi-edu（教务与文印管理模块）</p>
     * <p>【核心职责与功能定位】
     * 表示微信导出目录中的一个独立会话（单个联系人、群聊或“文件传输助手”），封装会话标识、展示名、
     * 导出目录相对路径及该会话下的消息集合，供解析器按会话完全隔离地执行时间排序、角色识别与任务提取，
     * 防止同名联系人或跨会话消息误合并。
     * </p>
     * <p>【依赖的核心组件与第三方库】JDK {@link Serializable}、{@link List}、{@link ArrayList}；Jackson JSON 反序列化。</p>
     * <p>【调用总览】
     * <ul>
     *   <li>上游调用方：{@link WechatStructuredParseRequest#conversations}、{@code WechatExportStructuredParser#parse}、
     *       {@code WechatExportStructuredParser#normalizeConversations}、{@code EduPrintExtraPaperAndWechatImportTest}</li>
     *   <li>下游交互：字段被解析后写入 {@code EduPrintOcrResult.SourceMessage} 与 {@code EduPrintOcrResult.PrintTaskItem}，
     *       其中 {@code conversationId} 与 {@code conversationName} 分别用于查询 {@code edu_print_record} 防重与匹配 {@code sys_user} 教师档案</li>
     * </ul>
     * </p>
     */
    public static class ConversationItem implements Serializable
    {
        /** Java 序列化版本 UID（无对应数据库字段） */
        private static final long serialVersionUID = 1L;

        /**
         * 微信会话唯一标识（如微信原始 wxid、群聊 chatroom ID 或导出工具生成的会话 ID）。
         * <p>对应数据库字段：经解析流转并落库保存后对应 {@code edu_print_record.source_conversation_id}（用于精确防重与“是否已登记”查询）。</p>
         * <p>兜底规则：若为空白，解析器按索引兜底生成 {@code "conv-" + convIdx}。</p>
         */
        private String conversationId;

        /**
         * 微信会话展示名称（如联系人备注名、群聊名称或 {@code "文件传输助手"}）。
         * <p>对应数据库字段：无直接映射（用于匹配 {@code sys_user.nick_name} 关联教师档案，并作为发送人缺省兜底值）。</p>
         * <p>特殊值说明：当值为 {@code "文件传输助手"} 时，解析器不会将发送人 {@code "我"} 覆写为会话名，以兼容经办人自发自收文件的场景。</p>
         */
        private String conversationName;

        /**
         * 会话在微信导出目录中的相对目录路径（如 {@code "联系人/张老师_1a2b3c4d"}）。
         * <p>对应数据库字段：无直接映射（仅用于与消息内 {@code exportMediaUrl} 拼接生成附件相对路径 {@code attachmentRelativePath}）。</p>
         * <p>优先级：若单条消息自身提供了 {@code MessageItem.folder}，则优先使用消息级目录，否则回退至本字段。</p>
         */
        private String folder;

        /**
         * 该会话下包含的结构化消息列表（解析时会按时间戳与原始下标进行稳定排序）。
         * <p>对应数据库字段：无直接映射（其明细转化为 {@code SourceMessage} 与 {@code PrintTaskItem}）。</p>
         * <p>默认值：初始化为空 {@link ArrayList}；为空或 {@code null} 时解析器会跳过当前会话。</p>
         */
        private List<MessageItem> messages = new ArrayList<>();

        /**
         * 获取微信会话唯一标识。
         *
         * <p>核心逻辑：返回当前会话节点的唯一 ID，用于隔离不同会话上下文并支撑防重查询。</p>
         * <p>事务/权限/校验：DTO 访问器不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；返回 {@code null} 或空白串时，{@code WechatExportStructuredParser#parse} 使用 {@code "conv-" + convIdx} 兜底。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
         *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：写入 {@code SourceMessage.conversationId} 与 {@code PrintTaskItem.sourceConversationId}，
         *       随后在 {@code EduOcrServiceImpl#checkExistingRecordsAndArrangeQueue} 中作为条件调用
         *       {@code EduPrintRecordMapper#selectEduPrintRecordList} 查询 {@code edu_print_record} 表</li>
         *   <li>返回流向：流向解析结果中的消息及任务条目，并最终返回前端用于防重展示与登记提交</li>
         * </ul>
         * </p>
         *
         * @return 微信会话唯一标识，未设置时返回 {@code null}
         */
        public String getConversationId()
        {
            return conversationId;
        }

        /**
         * 设置微信会话唯一标识。
         *
         * <p>核心逻辑：写入当前会话的唯一标识。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许传入 {@code null}，建议传入跨导出批次稳定不变的会话 ID 以保证防重准确性。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化、{@code WechatExportStructuredParser#normalizeConversations}（扁平消息归组时赋值）、
         *       {@code EduPrintExtraPaperAndWechatImportTest}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getConversationId()} 读取</li>
         * </ul>
         * </p>
         *
         * @param conversationId 微信会话唯一标识，允许为 {@code null}
         */
        public void setConversationId(String conversationId)
        {
            this.conversationId = conversationId;
        }

        /**
         * 获取微信会话展示名称。
         *
         * <p>核心逻辑：返回会话的联系人/群聊展示名称，用于展示来源、推断默认发送人及自动匹配系统教师。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；返回 {@code null} 或空白串时，解析器回退使用 {@code conversationId}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
         *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：写入 {@code PrintTaskItem.sourceConversationName} 后，由 {@code EduOcrServiceImpl#matchTeachersForTasks}
         *       调用 {@code EduTeacherMapper#selectEduTeacherList} 查询 {@code sys_user}/{@code sys_dept}/{@code sys_user_role}/{@code sys_role} 匹配教师</li>
         *   <li>返回流向：作为会话显示名、候选任务来源名及教师匹配候选名流向前端响应</li>
         * </ul>
         * </p>
         *
         * @return 会话展示名称，未设置时返回 {@code null}
         */
        public String getConversationName()
        {
            return conversationName;
        }

        /**
         * 设置微信会话展示名称。
         *
         * <p>核心逻辑：写入当前会话的联系人或群聊名称。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许传入 {@code null}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化、{@code WechatExportStructuredParser#normalizeConversations}、
         *       {@code EduPrintExtraPaperAndWechatImportTest}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getConversationName()} 读取</li>
         * </ul>
         * </p>
         *
         * @param conversationName 微信会话展示名称，允许为 {@code null}
         */
        public void setConversationName(String conversationName)
        {
            this.conversationName = conversationName;
        }

        /**
         * 获取会话在导出目录中的相对目录路径。
         *
         * <p>核心逻辑：返回会话级目录路径，供文件类消息在缺失显式 {@code attachmentRelativePath} 时拼接导出根目录下的附件路径。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；返回 {@code null} 或空白串且消息也未指定 {@code folder} 时，直接使用规范化后的 {@code exportMediaUrl}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
         *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无直接库表交互；参与拼接 {@code SourceMessage.attachmentRelativePath} 并传递给前端定位本地导出目录附件</li>
         *   <li>返回流向：作为 {@code convFolder} 参与消息目录回退及附件路径规范化拼接</li>
         * </ul>
         * </p>
         *
         * @return 会话相对目录路径（如 {@code "联系人/王老师"}），未设置时返回 {@code null}
         */
        public String getFolder()
        {
            return folder;
        }

        /**
         * 设置会话在导出目录中的相对目录路径。
         *
         * <p>核心逻辑：写入当前会话在导出包中的相对目录路径。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许包含正反斜杠或首尾斜杠（解析器会通过 {@code normalizePath} 统一规范化）。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化、{@code WechatExportStructuredParser#normalizeConversations}、
         *       {@code EduPrintExtraPaperAndWechatImportTest}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getFolder()} 读取</li>
         * </ul>
         * </p>
         *
         * @param folder 会话相对目录路径，允许为 {@code null}
         */
        public void setFolder(String folder)
        {
            this.folder = folder;
        }

        /**
         * 获取该会话下的结构化消息列表。
         *
         * <p>核心逻辑：返回当前会话内的全部消息条目，供解析器执行日期过滤、稳定排序及语义提取。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；若返回 {@code null} 或空列表，{@code WechatExportStructuredParser#parse} 会直接跳过当前会话。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
         *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}
         *       及 {@code WechatExportStructuredParser#normalizeConversations}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：列表内每条消息经解析转为 {@code SourceMessage} 并送入 {@code ChatPrefillParser#parse} 提取打印任务</li>
         *   <li>返回流向：在 {@code WechatExportStructuredParser#parse} 中遍历构建 {@code indexedList}</li>
         * </ul>
         * </p>
         *
         * @return 会话内的 {@link MessageItem} 列表，默认为空列表，外部显式置空时可能为 {@code null}
         */
        public List<MessageItem> getMessages()
        {
            return messages;
        }

        /**
         * 设置该会话下的结构化消息列表。
         *
         * <p>核心逻辑：写入属于当前会话的消息集合。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许传入 {@code null} 或含 {@code null} 元素的集合（解析时自动跳过 {@code null} 元素）。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化、{@code WechatExportStructuredParser#normalizeConversations}、
         *       {@code EduPrintExtraPaperAndWechatImportTest}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getMessages()} 读取</li>
         * </ul>
         * </p>
         *
         * @param messages 会话内的 {@link MessageItem} 列表，允许为 {@code null}
         */
        public void setMessages(List<MessageItem> messages)
        {
            this.messages = messages;
        }
    }

    /**
     * 微信导出单条结构化消息 DTO
     *
     * <p>【所属分层】Entity/Domain/DTO/VO（静态内部请求 DTO）</p>
     * <p>【所属模块】doupi-edu（教务与文印管理模块）</p>
     * <p>【核心职责与功能定位】
     * 承载单条微信聊天记录的完整原始元数据与多格式兼容字段（兼容不同版本微信导出工具字段命名差异，如
     * {@code id}/{@code serverId}、{@code conversationId}/{@code exportConversationId}、
     * {@code senderName}/{@code name}、{@code timestamp}/{@code createTime}/{@code datetime}/{@code timeStr} 等），
     * 供 {@code WechatExportStructuredParser} 生成跨批次稳定的消息标识、区分经办人与发起人角色、提取文件与引用内容及定位导出附件。
     * </p>
     * <p>【依赖的核心组件与第三方库】JDK {@link Serializable}；嵌套使用 {@link ContentData}；由 Jackson 自动反序列化。</p>
     * <p>【调用总览】
     * <ul>
     *   <li>上游调用方：{@link WechatStructuredParseRequest#messages}、{@link ConversationItem#messages}、
     *       {@code WechatExportStructuredParser#parse}、{@code WechatExportStructuredParser#normalizeConversations}、
     *       {@code WechatExportStructuredParser#buildStableMessageId}、{@code EduPrintExtraPaperAndWechatImportTest}</li>
     *   <li>下游交互：单条消息被规范化为 {@code EduPrintOcrResult.SourceMessage}，再交由 {@code ChatPrefillParser#parse}
     *       抽取 {@code PrintTaskItem}；其稳定消息标识与会话标识最终流入 {@code EduOcrServiceImpl#checkExistingRecordsAndArrangeQueue}
     *       与 {@code edu_print_record} 表的 {@code source_conversation_id}/{@code source_message_id} 进行防重比对</li>
     * </ul>
     * </p>
     */
    public static class MessageItem implements Serializable
    {
        /** Java 序列化版本 UID（无对应数据库字段） */
        private static final long serialVersionUID = 1L;

        /**
         * 微信本地消息 ID（localId，同一会话不同分片/日期内可能重复）。
         * <p>对应数据库字段：无直接单列映射，与 {@link #serverId} 或时间戳拼接生成稳定标识后对应 {@code edu_print_record.source_message_id}。</p>
         * <p>兜底规则：若为空，解析器依次回退至 {@link #serverId} 与 {@code "idx-" + (fallbackIndex + 1)}。</p>
         */
        private String id;

        /**
         * 微信服务端全局消息 ID（MsgSvrID，跨导出分片唯一）。
         * <p>对应数据库字段：无直接单列映射，参与组合生成 {@code edu_print_record.source_message_id}（优先格式 {@code id:serverId} 或 {@code serverId}）。</p>
         * <p>边界说明：值为 {@code null}、空串或 {@code "0"} 时视为无效服务端 ID，解析器自动降级使用秒级时间戳或时间字符串参与防冲突拼接。</p>
         */
        private String serverId;

        /**
         * 消息归属的会话唯一标识（主要用于扁平化 {@link WechatStructuredParseRequest#messages} 自动归组）。
         * <p>对应数据库字段：经归组与保存后对应 {@code edu_print_record.source_conversation_id}。</p>
         * <p>优先级：扁平消息归组时优先级高于 {@link #exportConversationId}。</p>
         */
        private String conversationId;

        /**
         * 微信导出工具生成的原始会话标识（{@link #conversationId} 为空时的兼容兜底字段）。
         * <p>对应数据库字段：无直接映射（归组后转为会话 ID 并最终对应 {@code edu_print_record.source_conversation_id}）。</p>
         */
        private String exportConversationId;

        /**
         * 消息归属的会话展示名称（扁平化消息归组时用于填充 {@link ConversationItem#conversationName}）。
         * <p>对应数据库字段：无直接映射（用于教师姓名自动匹配与前端来源展示）。</p>
         */
        private String conversationName;

        /**
         * 微信导出工具原始会话名称（{@link #conversationName} 为空时的兼容兜底字段）。
         * <p>对应数据库字段：无直接映射（扁平归组时作为次优会话展示名）。</p>
         */
        private String exportConversationName;

        /**
         * 消息所属会话在导出目录中的相对目录路径（单条消息级覆写值）。
         * <p>对应数据库字段：无直接映射（用于与 {@link #exportMediaUrl} 拼接附件相对路径；优先级高于 {@link ConversationItem#folder}）。</p>
         */
        private String folder;

        /**
         * 消息发送人显示名称（首选发送人字段）。
         * <p>对应数据库字段：无直接映射（用于匹配 {@code sys_user.nick_name} 推导申请教师 {@code edu_print_record.teacher_id}）。</p>
         * <p>兜底链路：{@code senderName} → {@link #name} → 经办人标为 {@code "我"} / 对方回退为会话名。</p>
         */
        private String senderName;

        /**
         * 导出格式中的发送人名称兼容字段（{@link #senderName} 为空时使用）。
         * <p>对应数据库字段：无直接映射（参与发送人解析与扁平消息会话名兜底）。</p>
         */
        private String name;

        /**
         * 消息发送方向/角色标识兼容字段。
         * <p>对应数据库字段：无直接映射。</p>
         * <p>字典/枚举约定：值为 {@code "assistant"}（忽略大小写）时，解析器将其判定为经办人（“我”）发送的消息，与 {@code isSender = true} 等效。</p>
         */
        private String from;

        /**
         * 是否由当前微信导出账号本人（文印室经办人“我”）发送。
         * <p>对应数据库字段：无直接映射。</p>
         * <p>取值语义：{@code true} 表示“我”发送；{@code false} 或 {@code null} 表示对方发送（或未标记）；
         * 用于区分他人会话中经办人的回复文字（标记为 {@code "operator"} 避免误抽为打印需求）与“文件传输助手”自发自收场景。</p>
         */
        private Boolean isSender;

        /**
         * 微信消息类型标识。
         * <p>对应数据库字段：无直接映射。</p>
         * <p>字典/枚举取值（解析器按以下规则映射为 {@code SourceMessage.type}）：
         * <ul>
         *   <li>文件类：{@code "文件"} / {@code "file"}（忽略大小写）→ {@code "file"}</li>
         *   <li>引用类：{@code "引用消息"} / {@code "quote"}（忽略大小写）→ {@code "text"} / {@code "operator"} / {@code "context"}</li>
         *   <li>经办人回复：{@code "operator"}（忽略大小写）→ {@code "operator"}</li>
         *   <li>纯文本类：{@code null} / 空白 / {@code "普通文本"} / {@code "文本"} / {@code "text"}（忽略大小写）→ {@code "text"} 或 {@code "operator"}</li>
         *   <li>其他类型（图片、表情、语音、撤回等）：统一归类为 {@code "context"} 仅作上下文保留</li>
         * </ul>
         * </p>
         */
        private String type;

        /**
         * 消息发送时间戳（自动兼容 10 位秒级时间戳与 13 位毫秒级时间戳）。
         * <p>对应数据库字段：无直接映射（用于日期窗口过滤、会话内稳定排序、格式化时间展示及无有效 {@link #serverId} 时生成稳定消息 ID）。</p>
         * <p>换算规则：大于 {@code 10_000_000_000L} 时除以 {@code 1000L} 折算为秒级时间戳；优先级高于 {@link #createTime}。</p>
         */
        private Long timestamp;

        /**
         * 消息创建时间戳兼容字段（{@link #timestamp} 为空时使用，同样兼容秒级与毫秒级）。
         * <p>对应数据库字段：无直接映射。</p>
         */
        private Long createTime;

        /**
         * 消息格式化日期时间字符串（如 {@code "2026/10/01 09:00:00"} 或 {@code "2026-10-01 09:00:00"}）。
         * <p>对应数据库字段：无直接映射（用于时间展示、无时间戳时反推秒级时间戳与日期过滤，以及兜底生成稳定消息 ID）。</p>
         * <p>优先级：高于 {@link #timeStr}。</p>
         */
        private String datetime;

        /**
         * 消息时间文本兼容字段（{@link #datetime} 为空时使用）。
         * <p>对应数据库字段：无直接映射。</p>
         */
        private String timeStr;

        /**
         * 消息正文文本内容。
         * <p>对应数据库字段：无直接映射（供 {@code ChatPrefillParser} 提取印刷份数、单双面、纸张规格、材料名称等槽位）。</p>
         * <p>用途说明：纯文本消息直接作为正文；引用消息优先取本字段；文件消息在 {@link #fileTitle} 与 {@code contentData.title} 均为空时作为文件名兜底。</p>
         */
        private String content;

        /**
         * 复合消息结构化载荷（常见于微信导出的文件消息与引用回复消息）。
         * <p>对应数据库字段：无直接映射（参见 {@link ContentData} 各子字段说明）。</p>
         */
        private ContentData contentData;

        /**
         * 文件类消息的显式原文件名（如 {@code "高一数学国庆作业.pdf"}）。
         * <p>对应数据库字段：无直接映射（经解析后作为候选任务的原文档名 {@code originalDocName} 与默认印刷名称 {@code printName}）。</p>
         * <p>解析优先级：{@code fileTitle} → {@code contentData.title} → {@link #content} → 兜底 {@code "未命名文件"}。</p>
         */
        private String fileTitle;

        /**
         * 引用消息的兼容正文内容（当引用消息的 {@link #content} 为空时回退读取）。
         * <p>对应数据库字段：无直接映射。</p>
         */
        private String quoteContent;

        /**
         * 微信导出目录内该消息对应媒体/附件的相对 URL 路径（如 {@code "files/file_xxxx_作业.pdf"}）。
         * <p>对应数据库字段：无直接映射（用于精确匹配本地导出目录中的物理附件，并在消息 ID 碰撞时作为消歧后缀）。</p>
         * <p>缺失判定：文件消息若本字段为空白，则会被标记为 {@code attachmentMissing = true}。</p>
         */
        private String exportMediaUrl;

        /**
         * 相对于导出根目录的完整附件相对路径（如 {@code "联系人/张老师_1a2b3c4d/files/xxx.pdf"}）。
         * <p>对应数据库字段：无直接映射（前端据此定位本地导出目录文件并在确认登记时上传至学校服务器，上传后服务端 URL 落库至 {@code edu_print_record.attachment}）。</p>
         * <p>自动拼接：若本字段为空且 {@link #exportMediaUrl} 非空，解析器会自动使用 {@code folder + "/" + exportMediaUrl} 规范化生成。</p>
         */
        private String attachmentRelativePath;

        /**
         * 导出阶段解析或复制媒体附件失败时的错误描述（如文件未下载、本地已清理等）。
         * <p>对应数据库字段：无直接映射（非空时会同步将 {@code SourceMessage.attachmentMissing} 置为 {@code true} 并透传给前端提示）。</p>
         */
        private String exportMediaError;

        /**
         * 附件是否缺失的显式布尔标记。
         * <p>对应数据库字段：无直接映射。</p>
         * <p>取值语义：{@code true} 表示附件明确缺失；最终缺失状态由 {@code Boolean.TRUE.equals(attachmentMissing) || exportMediaUrl为空 || exportMediaError非空} 联合判定。</p>
         */
        private Boolean attachmentMissing;

        /**
         * 获取微信本地消息 ID（localId）。
         *
         * <p>核心逻辑：读取原始本地消息标识，供解析器与 {@link #serverId} 或时间戳组合构建跨导入批次不变的稳定消息 ID。</p>
         * <p>事务/权限/校验：DTO 访问器不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；返回 {@code null} 或空白串时，{@code buildStableMessageId} 依次回退至 {@code serverId} 或 {@code "idx-" + (fallbackIndex + 1)}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
         *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}
         *       → {@code WechatExportStructuredParser#buildStableMessageId}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：组合后的 {@code rawMessageId} 流入 {@code SourceMessage}/{@code PrintTaskItem}，
         *       最终在 {@code EduOcrServiceImpl#checkExistingRecordsAndArrangeQueue} 中与 {@code edu_print_record.source_message_id} 比对防重</li>
         *   <li>返回流向：返回至 {@code buildStableMessageId} 作为 {@code baseId} 首选来源</li>
         * </ul>
         * </p>
         *
         * @return 本地消息 ID 字符串，未设置时返回 {@code null}
         */
        public String getId()
        {
            return id;
        }

        /**
         * 设置微信本地消息 ID（localId）。
         *
         * <p>核心逻辑：写入消息的本地 ID。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许为 {@code null}，跨分片允许存在重复 localId（下游会结合 {@code serverId} 或时间消歧）。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化（{@code POST /edu/record/structured-parse}）、{@code EduPrintExtraPaperAndWechatImportTest}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getId()} 读取</li>
         * </ul>
         * </p>
         *
         * @param id 微信本地消息 ID，允许为 {@code null}
         */
        public void setId(String id)
        {
            this.id = id;
        }

        /**
         * 获取微信服务端全局消息 ID（MsgSvrID）。
         *
         * <p>核心逻辑：读取微信服务端唯一消息 ID，作为生成跨日期/跨分片稳定消息标识的最高优先级消歧因子。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；返回 {@code null}、空串或 {@code "0"} 时，下游将其视为无效服务端 ID 并降级使用时间戳/时间文本拼接。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
         *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}
         *       → {@code WechatExportStructuredParser#buildStableMessageId}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：参与生成 {@code sourceMessageId}，间接用于 {@code EduPrintRecordMapper#selectEduPrintRecordList} 查询 {@code edu_print_record} 后的内存匹配</li>
         *   <li>返回流向：返回至 {@code buildStableMessageId} 拼装稳定消息标识</li>
         * </ul>
         * </p>
         *
         * @return 微信服务端消息 ID，未设置时返回 {@code null}
         */
        public String getServerId()
        {
            return serverId;
        }

        /**
         * 设置微信服务端全局消息 ID（MsgSvrID）。
         *
         * <p>核心逻辑：写入服务端全局唯一消息 ID。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许为 {@code null} 或 {@code "0"}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化（{@code POST /edu/record/structured-parse}）、{@code EduPrintExtraPaperAndWechatImportTest}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getServerId()} 读取</li>
         * </ul>
         * </p>
         *
         * @param serverId 微信服务端消息 ID，允许为 {@code null}
         */
        public void setServerId(String serverId)
        {
            this.serverId = serverId;
        }

        /**
         * 获取消息级会话唯一标识。
         *
         * <p>核心逻辑：在扁平化消息列表输入模式下，提供单条消息所属的会话 ID 用于自动归组。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；返回 {@code null} 或空白串时，{@code normalizeConversations} 回退读取 {@link #getExportConversationId()}，均为空则归入 {@code "default-conv"}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
         *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}
         *       → {@code WechatExportStructuredParser#normalizeConversations}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：写入归组后的 {@link ConversationItem#setConversationId(String)}，后续用于 {@code edu_print_record.source_conversation_id} 防重查询</li>
         *   <li>返回流向：作为扁平消息归组 Map 的分组键</li>
         * </ul>
         * </p>
         *
         * @return 消息归属的会话唯一标识，未设置时返回 {@code null}
         */
        public String getConversationId()
        {
            return conversationId;
        }

        /**
         * 设置消息级会话唯一标识。
         *
         * <p>核心逻辑：写入单条消息归属的会话 ID（主要在扁平消息传输模式下使用）。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许为 {@code null}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化（{@code POST /edu/record/structured-parse}）、{@code EduPrintExtraPaperAndWechatImportTest}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getConversationId()} 读取</li>
         * </ul>
         * </p>
         *
         * @param conversationId 消息归属会话 ID，允许为 {@code null}
         */
        public void setConversationId(String conversationId)
        {
            this.conversationId = conversationId;
        }

        /**
         * 获取微信导出工具原始会话标识（兼容字段）。
         *
         * <p>核心逻辑：当 {@link #conversationId} 为空时，作为扁平消息归组的次优会话 ID 来源。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；返回 {@code null} 时继续回退为 {@code "default-conv"}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
         *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}
         *       → {@code WechatExportStructuredParser#normalizeConversations}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：归组后写入 {@link ConversationItem#setConversationId(String)} 并流向 {@code edu_print_record.source_conversation_id} 防重逻辑</li>
         *   <li>返回流向：作为 {@code firstNonBlank} 的第二候选会话 ID</li>
         * </ul>
         * </p>
         *
         * @return 导出工具原始会话 ID，未设置时返回 {@code null}
         */
        public String getExportConversationId()
        {
            return exportConversationId;
        }

        /**
         * 设置微信导出工具原始会话标识（兼容字段）。
         *
         * <p>核心逻辑：写入导出工具原始会话 ID。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许为 {@code null}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化（{@code POST /edu/record/structured-parse}）、{@code EduPrintExtraPaperAndWechatImportTest}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getExportConversationId()} 读取</li>
         * </ul>
         * </p>
         *
         * @param exportConversationId 导出工具原始会话 ID，允许为 {@code null}
         */
        public void setExportConversationId(String exportConversationId)
        {
            this.exportConversationId = exportConversationId;
        }

        /**
         * 获取消息级会话展示名称。
         *
         * <p>核心逻辑：在扁平消息归组时，优先作为新建 {@link ConversationItem} 的展示名称。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；为空时依次回退至 {@link #exportConversationName}、{@link #senderName}、{@link #name} 与会话 ID。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
         *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}
         *       → {@code WechatExportStructuredParser#normalizeConversations}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：写入归组会话的 {@code conversationName}，进而参与 {@code EduOcrServiceImpl#matchTeachersForTasks} 匹配 {@code sys_user} 教师档案</li>
         *   <li>返回流向：作为扁平归组会话名称的首选候选值</li>
         * </ul>
         * </p>
         *
         * @return 会话展示名称，未设置时返回 {@code null}
         */
        public String getConversationName()
        {
            return conversationName;
        }

        /**
         * 设置消息级会话展示名称。
         *
         * <p>核心逻辑：写入单条消息携带的会话展示名称。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许为 {@code null}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化（{@code POST /edu/record/structured-parse}）、{@code EduPrintExtraPaperAndWechatImportTest}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getConversationName()} 读取</li>
         * </ul>
         * </p>
         *
         * @param conversationName 会话展示名称，允许为 {@code null}
         */
        public void setConversationName(String conversationName)
        {
            this.conversationName = conversationName;
        }

        /**
         * 获取微信导出工具原始会话名称（兼容字段）。
         *
         * <p>核心逻辑：在扁平消息归组且 {@link #conversationName} 为空时，作为次优会话展示名称。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；为空时继续回退至发送人姓名或会话 ID。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
         *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}
         *       → {@code WechatExportStructuredParser#normalizeConversations}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：写入归组会话名称并参与后续教师档案匹配</li>
         *   <li>返回流向：作为 {@code firstNonBlank} 的第二候选会话名</li>
         * </ul>
         * </p>
         *
         * @return 导出工具原始会话名称，未设置时返回 {@code null}
         */
        public String getExportConversationName()
        {
            return exportConversationName;
        }

        /**
         * 设置微信导出工具原始会话名称（兼容字段）。
         *
         * <p>核心逻辑：写入导出工具原始会话名称。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许为 {@code null}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化（{@code POST /edu/record/structured-parse}）、{@code EduPrintExtraPaperAndWechatImportTest}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getExportConversationName()} 读取</li>
         * </ul>
         * </p>
         *
         * @param exportConversationName 导出工具原始会话名称，允许为 {@code null}
         */
        public void setExportConversationName(String exportConversationName)
        {
            this.exportConversationName = exportConversationName;
        }

        /**
         * 获取单条消息所在的导出相对目录路径。
         *
         * <p>核心逻辑：提供消息级目录覆写值；解析文件消息附件相对路径及扁平消息归组时均会读取本字段。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；返回 {@code null} 或空白串时，解析器回退使用所属 {@link ConversationItem#getFolder()}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
         *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}
         *       及 {@code WechatExportStructuredParser#normalizeConversations}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无直接库表交互；与 {@code exportMediaUrl} 拼接生成 {@code SourceMessage.attachmentRelativePath}</li>
         *   <li>返回流向：流向 {@code msgFolder} 局部变量及归组后会话的 {@code folder} 属性</li>
         * </ul>
         * </p>
         *
         * @return 消息所在相对目录路径，未设置时返回 {@code null}
         */
        public String getFolder()
        {
            return folder;
        }

        /**
         * 设置单条消息所在的导出相对目录路径。
         *
         * <p>核心逻辑：写入单条消息级别的导出目录路径。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许为 {@code null}，斜杠方向由下游 {@code normalizePath} 统一标准化。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化（{@code POST /edu/record/structured-parse}）、{@code EduPrintExtraPaperAndWechatImportTest}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getFolder()} 读取</li>
         * </ul>
         * </p>
         *
         * @param folder 导出相对目录路径，允许为 {@code null}
         */
        public void setFolder(String folder)
        {
            this.folder = folder;
        }

        /**
         * 获取消息发送人显示名称（首选字段）。
         *
         * <p>核心逻辑：读取发送人姓名，用于填充 {@code SourceMessage.sender}、拼接聊天文本上下文以及匹配系统内教师档案。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；为空时回退至 {@link #getName()}；若非经办人但值为 {@code "我"} 且会话不是“文件传输助手”，解析器会自动修正为会话名。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
         *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}
         *       及 {@code WechatExportStructuredParser#normalizeConversations}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：经 {@code SourceMessage.sender} 传递至 {@code PrintTaskItem.sender}，由 {@code EduOcrServiceImpl#matchTeachersForTasks}
         *       对照 {@code EduTeacherMapper#selectEduTeacherList}（{@code sys_user}）执行唯一教师匹配</li>
         *   <li>返回流向：返回至解析器确定发送人名称及扁平归组兜底会话名</li>
         * </ul>
         * </p>
         *
         * @return 发送人显示名称，未设置时返回 {@code null}
         */
        public String getSenderName()
        {
            return senderName;
        }

        /**
         * 设置消息发送人显示名称（首选字段）。
         *
         * <p>核心逻辑：写入消息发送人名称。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许为 {@code null}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化（{@code POST /edu/record/structured-parse}）、{@code EduPrintExtraPaperAndWechatImportTest}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getSenderName()} 读取</li>
         * </ul>
         * </p>
         *
         * @param senderName 发送人显示名称，允许为 {@code null}
         */
        public void setSenderName(String senderName)
        {
            this.senderName = senderName;
        }

        /**
         * 获取发送人名称兼容字段。
         *
         * <p>核心逻辑：当 {@link #senderName} 为空时，作为兼容微信导出 JSON {@code name} 字段的发送人姓名来源。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；与 {@code senderName} 均为空时，解析器根据是否经办人回退为 {@code "我"} 或会话名。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
         *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}
         *       及 {@code WechatExportStructuredParser#normalizeConversations}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：写入 {@code SourceMessage.sender} 并参与后续教师档案匹配</li>
         *   <li>返回流向：作为发送人解析与扁平会话名回退链路的候选值</li>
         * </ul>
         * </p>
         *
         * @return 兼容格式的发送人名称，未设置时返回 {@code null}
         */
        public String getName()
        {
            return name;
        }

        /**
         * 设置发送人名称兼容字段。
         *
         * <p>核心逻辑：写入微信导出格式中的 {@code name} 发送人属性。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许为 {@code null}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化（{@code POST /edu/record/structured-parse}）、{@code EduPrintExtraPaperAndWechatImportTest}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getName()} 读取</li>
         * </ul>
         * </p>
         *
         * @param name 兼容格式的发送人名称，允许为 {@code null}
         */
        public void setName(String name)
        {
            this.name = name;
        }

        /**
         * 获取消息发送方向/角色标识兼容字段。
         *
         * <p>核心逻辑：辅助判断当前消息是否由文印经办人（“我”）发送，并用于检测会话内是否存在对方发送的消息。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；仅当值为 {@code "assistant"}（忽略大小写）时触发经办人判定，{@code null} 或其他值均安全视为非经办人标记。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
         *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}
         *       及 {@code WechatExportStructuredParser#isOperatorMessage}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无直接库表交互；决定消息类型归为 {@code "operator"}（经办人回复）还是 {@code "text"}（客户需求）</li>
         *   <li>返回流向：流向 {@code hasNonSenderMessages} 与 {@code isOperatorMessage} 判定分支</li>
         * </ul>
         * </p>
         *
         * @return 发送方向/角色标识（如 {@code "assistant"}），未设置时返回 {@code null}
         */
        public String getFrom()
        {
            return from;
        }

        /**
         * 设置消息发送方向/角色标识兼容字段。
         *
         * <p>核心逻辑：写入消息发送方向标识。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许为 {@code null}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化（{@code POST /edu/record/structured-parse}）、{@code EduPrintExtraPaperAndWechatImportTest}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getFrom()} 读取</li>
         * </ul>
         * </p>
         *
         * @param from 发送方向/角色标识，允许为 {@code null}
         */
        public void setFrom(String from)
        {
            this.from = from;
        }

        /**
         * 获取是否由导出账号本人（经办人“我”）发送的标记。
         *
         * <p>核心逻辑：判断消息是否由本人发出，从而区分普通联系人会话中“经办人回复文字”（不抽取为打印任务）与“文件传输助手”自发自收场景。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；下游一律使用 {@code Boolean.TRUE.equals(...)} 安全判真，{@code null} 等效于 {@code false}，避免自动拆箱空指针。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
         *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}
         *       及 {@code WechatExportStructuredParser#isOperatorMessage}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无直接库表交互；影响 {@code SourceMessage.type}（{@code "operator"} 或 {@code "text"}）及发送人兜底名称</li>
         *   <li>返回流向：流向 {@code hasNonSenderMessages} 与 {@code isOperatorMessage} 判断逻辑</li>
         * </ul>
         * </p>
         *
         * @return {@code true} 表示本人发送，{@code false} 或 {@code null} 表示非本人发送或未标记
         */
        public Boolean getIsSender()
        {
            return isSender;
        }

        /**
         * 设置是否由导出账号本人（经办人“我”）发送的标记。
         *
         * <p>核心逻辑：写入消息是否为本人发送的布尔标记。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许为 {@code null}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化（{@code POST /edu/record/structured-parse}）、{@code EduPrintExtraPaperAndWechatImportTest}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getIsSender()} 读取</li>
         * </ul>
         * </p>
         *
         * @param isSender 是否本人发送，允许为 {@code null}
         */
        public void setIsSender(Boolean isSender)
        {
            this.isSender = isSender;
        }

        /**
         * 获取微信消息类型标识。
         *
         * <p>核心逻辑：返回消息原始类型，驱动解析器分发至文件、引用、经办人回复、纯文本或上下文（context）五类处理分支。</p>
         * <p>事务/权限/校验：DTO 访问器不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；返回 {@code null} 或空白串时，{@code isPlainTextType} 将其按普通文本消息处理。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
         *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}
         *       及 {@code WechatExportStructuredParser#isOperatorMessage}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无直接库表交互；决定 {@code SourceMessage.type} 并影响 {@code ChatPrefillParser} 是否为该消息生成待打印候选任务</li>
         *   <li>返回流向：返回至 {@code isFileType}/{@code isQuoteType}/{@code isPlainTextType}/{@code isOperatorMessage} 类型判定方法</li>
         * </ul>
         * </p>
         *
         * @return 原始消息类型（如 {@code "文件"}、{@code "普通文本"}、{@code "引用消息"}、{@code "operator"}），未设置时返回 {@code null}
         */
        public String getType()
        {
            return type;
        }

        /**
         * 设置微信消息类型标识。
         *
         * <p>核心逻辑：写入消息的原始类型标识。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许为 {@code null}（等效于普通文本）。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化（{@code POST /edu/record/structured-parse}）、{@code EduPrintExtraPaperAndWechatImportTest}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getType()} 读取</li>
         * </ul>
         * </p>
         *
         * @param type 消息类型标识，允许为 {@code null}
         */
        public void setType(String type)
        {
            this.type = type;
        }

        /**
         * 获取消息发送时间戳（秒级或毫秒级）。
         *
         * <p>核心逻辑：提供优先时间戳，用于日期筛选、会话内按时间升序稳定排序、时间格式化及无有效 {@code serverId} 时的稳定消息 ID 生成。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；返回 {@code null} 或非正数时，{@code resolveEpochSeconds} 回退读取 {@link #getCreateTime()} 与日期文本；大于 {@code 10_000_000_000L} 时自动按毫秒除以 1000 转为秒。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
         *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}
         *       → {@code WechatExportStructuredParser#resolveEpochSeconds}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无直接库表交互；推导出的秒级时间戳用于消息排序及拼接 {@code rawMessageId}</li>
         *   <li>返回流向：返回至 {@code resolveEpochSeconds} 换算为 {@code epochSec}</li>
         * </ul>
         * </p>
         *
         * @return 秒级或毫秒级时间戳，未设置时返回 {@code null}
         */
        public Long getTimestamp()
        {
            return timestamp;
        }

        /**
         * 设置消息发送时间戳（秒级或毫秒级）。
         *
         * <p>核心逻辑：写入消息发送时间戳。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许为 {@code null}，兼容 10 位秒与 13 位毫秒两种数值单位。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化（{@code POST /edu/record/structured-parse}）、{@code EduPrintExtraPaperAndWechatImportTest}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getTimestamp()} 读取</li>
         * </ul>
         * </p>
         *
         * @param timestamp 发送时间戳（秒或毫秒），允许为 {@code null}
         */
        public void setTimestamp(Long timestamp)
        {
            this.timestamp = timestamp;
        }

        /**
         * 获取消息创建时间戳兼容字段（秒级或毫秒级）。
         *
         * <p>核心逻辑：当 {@link #timestamp} 为空时，作为兼容导出格式 {@code createTime} 的备选时间戳。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；返回 {@code null} 或非正数时，下游继续尝试从 {@link #datetime}/{@link #timeStr} 正则解析时间戳。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
         *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}
         *       → {@code WechatExportStructuredParser#resolveEpochSeconds}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无直接库表交互</li>
         *   <li>返回流向：返回至 {@code resolveEpochSeconds} 作为 {@code timestamp} 的回退值</li>
         * </ul>
         * </p>
         *
         * @return 创建时间戳（秒或毫秒），未设置时返回 {@code null}
         */
        public Long getCreateTime()
        {
            return createTime;
        }

        /**
         * 设置消息创建时间戳兼容字段（秒级或毫秒级）。
         *
         * <p>核心逻辑：写入消息创建时间戳。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许为 {@code null}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化（{@code POST /edu/record/structured-parse}）、{@code EduPrintExtraPaperAndWechatImportTest}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getCreateTime()} 读取</li>
         * </ul>
         * </p>
         *
         * @param createTime 创建时间戳（秒或毫秒），允许为 {@code null}
         */
        public void setCreateTime(Long createTime)
        {
            this.createTime = createTime;
        }

        /**
         * 获取消息格式化日期时间字符串。
         *
         * <p>核心逻辑：读取原始日期时间文本，用于规范化为 {@code yyyy-MM-dd HH:mm:ss} 展示、无数值时间戳时反推秒级时间戳，以及在缺失服务端 ID 与时间戳时参与稳定消息 ID 拼接。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；返回 {@code null} 或非法日期格式时，下游捕获解析异常并安全降级至 {@link #getTimeStr()} 或 {@code epochSec}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
         *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}
         *       → {@code resolveEpochSeconds} / {@code resolveFormattedTime} / {@code buildStableMessageId}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无直接库表交互；格式化后写入 {@code SourceMessage.time} 并拼入聊天全文</li>
         *   <li>返回流向：流向时间解析、格式化展示与稳定消息 ID 生成逻辑</li>
         * </ul>
         * </p>
         *
         * @return 格式化日期时间字符串（如 {@code "2026/10/01 09:00:00"}），未设置时返回 {@code null}
         */
        public String getDatetime()
        {
            return datetime;
        }

        /**
         * 设置消息格式化日期时间字符串。
         *
         * <p>核心逻辑：写入消息的日期时间字符串。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许为 {@code null}，支持 {@code -}、{@code /}、{@code .} 及中文年月日分隔符。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化（{@code POST /edu/record/structured-parse}）、{@code EduPrintExtraPaperAndWechatImportTest}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getDatetime()} 读取</li>
         * </ul>
         * </p>
         *
         * @param datetime 日期时间字符串，允许为 {@code null}
         */
        public void setDatetime(String datetime)
        {
            this.datetime = datetime;
        }

        /**
         * 获取消息时间文本兼容字段。
         *
         * <p>核心逻辑：当 {@link #datetime} 为空时，作为次优时间字符串用于时间展示、时间戳推算及稳定消息 ID 兜底拼接。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；为空或格式不可识别时，下游安全回退至时间戳格式化或 {@code null}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
         *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}
         *       → {@code resolveEpochSeconds} / {@code resolveFormattedTime} / {@code buildStableMessageId}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无直接库表交互</li>
         *   <li>返回流向：作为 {@code datetime} 的回退时间文本参与时间解析与消息标识生成</li>
         * </ul>
         * </p>
         *
         * @return 兼容格式的时间文本，未设置时返回 {@code null}
         */
        public String getTimeStr()
        {
            return timeStr;
        }

        /**
         * 设置消息时间文本兼容字段。
         *
         * <p>核心逻辑：写入兼容格式的消息时间字符串。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许为 {@code null}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化（{@code POST /edu/record/structured-parse}）、{@code EduPrintExtraPaperAndWechatImportTest}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getTimeStr()} 读取</li>
         * </ul>
         * </p>
         *
         * @param timeStr 兼容格式的时间字符串，允许为 {@code null}
         */
        public void setTimeStr(String timeStr)
        {
            this.timeStr = timeStr;
        }

        /**
         * 获取消息正文文本内容。
         *
         * <p>核心逻辑：读取文本、引用或经办人回复消息的正文，并在文件消息缺失标题时作为文件名第三顺位兜底。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；返回 {@code null} 时下游统一做判空并转为空串、{@code "[" + rawType + "]"} 或 {@code "未命名文件"}，防止空指针。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
         *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}
         *       / {@code resolveFileTitle} / {@code resolveQuoteText}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：写入 {@code SourceMessage.text} 并送入 {@code ChatPrefillParser#parse} 抽取印刷份数、单双面、纸张等字段</li>
         *   <li>返回流向：流向消息规范化正文与会话合并文本 {@code convRawText}</li>
         * </ul>
         * </p>
         *
         * @return 消息正文内容，未设置时返回 {@code null}
         */
        public String getContent()
        {
            return content;
        }

        /**
         * 设置消息正文文本内容。
         *
         * <p>核心逻辑：写入消息正文文本。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许为 {@code null} 或含首尾空白（解析器会自动 {@code trim()}）。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化（{@code POST /edu/record/structured-parse}）、{@code EduPrintExtraPaperAndWechatImportTest}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getContent()} 读取</li>
         * </ul>
         * </p>
         *
         * @param content 消息正文文本，允许为 {@code null}
         */
        public void setContent(String content)
        {
            this.content = content;
        }

        /**
         * 获取复合消息的结构化载荷对象（{@link ContentData}）。
         *
         * <p>核心逻辑：返回文件消息或引用消息的嵌套结构化内容，供解析器提取原始文件名（{@code title}）或引用回复正文（{@code content}/{@code title}）。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；普通纯文本消息通常为 {@code null}，下游 {@code resolveFileTitle} 与 {@code resolveQuoteText} 均先判空再访问子属性。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
         *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}
         *       → {@code resolveFileTitle} / {@code resolveQuoteText}</li>
         *   <li>内部依赖：关联内部类 {@link ContentData}</li>
         *   <li>下游交互：无直接库表交互；提取的文件名或引用文本写入 {@code SourceMessage} 参与打印需求抽取</li>
         *   <li>返回流向：返回至 {@code resolveFileTitle} 与 {@code resolveQuoteText} 读取子字段</li>
         * </ul>
         * </p>
         *
         * @return 复合消息结构化载荷 {@link ContentData}，纯文本消息或未提供时为 {@code null}
         */
        public ContentData getContentData()
        {
            return contentData;
        }

        /**
         * 设置复合消息的结构化载荷对象（{@link ContentData}）。
         *
         * <p>核心逻辑：写入文件/引用类消息的嵌套载荷。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许为 {@code null}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化（{@code POST /edu/record/structured-parse}）、{@code EduPrintExtraPaperAndWechatImportTest}</li>
         *   <li>内部依赖：关联内部类 {@link ContentData}</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getContentData()} 读取</li>
         * </ul>
         * </p>
         *
         * @param contentData 复合消息结构化载荷，允许为 {@code null}
         */
        public void setContentData(ContentData contentData)
        {
            this.contentData = contentData;
        }

        /**
         * 获取文件类消息的显式原文件名。
         *
         * <p>核心逻辑：在解析文件消息时作为第一优先级文件名来源；在引用消息中当正文、{@code quoteContent} 与 {@code contentData} 均为空时作为最终兜底文本。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；返回 {@code null} 或空白串时，{@code resolveFileTitle} 自动回退至 {@code contentData.title} 与 {@code content}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
         *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}
         *       → {@code resolveFileTitle} / {@code resolveQuoteText}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：提取的文件名写入 {@code SourceMessage.fileName} 与 {@code PrintTaskItem.printName}，
         *       后续由 {@code EduOcrServiceImpl#checkExistingRecordsAndArrangeQueue} 用于按材料名称查询 {@code edu_print_record} 排查疑似重复</li>
         *   <li>返回流向：返回至 {@code resolveFileTitle}/{@code resolveQuoteText} 决定文件名与消息展示文本</li>
         * </ul>
         * </p>
         *
         * @return 文件原始标题/文件名，未设置时返回 {@code null}
         */
        public String getFileTitle()
        {
            return fileTitle;
        }

        /**
         * 设置文件类消息的显式原文件名。
         *
         * <p>核心逻辑：写入文件类消息的原始文件名。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许为 {@code null}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化（{@code POST /edu/record/structured-parse}）、{@code EduPrintExtraPaperAndWechatImportTest}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getFileTitle()} 读取</li>
         * </ul>
         * </p>
         *
         * @param fileTitle 文件原始标题/文件名，允许为 {@code null}
         */
        public void setFileTitle(String fileTitle)
        {
            this.fileTitle = fileTitle;
        }

        /**
         * 获取引用消息的兼容正文内容。
         *
         * <p>核心逻辑：当引用消息的 {@link #content} 为空时，作为第二顺位正文来源提取打印要求文本。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；为空时继续回退读取 {@code contentData.content}、{@code contentData.title} 与 {@link #fileTitle}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
         *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}
         *       → {@code WechatExportStructuredParser#resolveQuoteText}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无直接库表交互；提取结果写入 {@code SourceMessage.text} 并参与 {@code ChatPrefillParser} 意图解析</li>
         *   <li>返回流向：返回至 {@code resolveQuoteText} 作为引用消息文本候选</li>
         * </ul>
         * </p>
         *
         * @return 引用消息正文兼容字段，未设置时返回 {@code null}
         */
        public String getQuoteContent()
        {
            return quoteContent;
        }

        /**
         * 设置引用消息的兼容正文内容。
         *
         * <p>核心逻辑：写入引用消息的备选正文内容。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许为 {@code null}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化（{@code POST /edu/record/structured-parse}）、{@code EduPrintExtraPaperAndWechatImportTest}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getQuoteContent()} 读取</li>
         * </ul>
         * </p>
         *
         * @param quoteContent 引用消息正文内容，允许为 {@code null}
         */
        public void setQuoteContent(String quoteContent)
        {
            this.quoteContent = quoteContent;
        }

        /**
         * 获取导出目录内媒体附件的相对 URL 路径。
         *
         * <p>核心逻辑：提供文件消息在会话导出子目录中的物理附件位置，用于拼接导出根目录附件路径、判断附件是否缺失，以及在同时间戳消息 ID 冲突时作为唯一消歧标识。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；文件消息中本字段为 {@code null} 或空白时，解析器会将 {@code SourceMessage.attachmentMissing} 标记为 {@code true}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
         *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}
         *       及 {@code WechatExportStructuredParser#buildStableMessageId}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无直接库表交互；写入 {@code SourceMessage.exportMediaUrl} 并参与计算 {@code attachmentRelativePath} 与 {@code attachmentMissing}</li>
         *   <li>返回流向：流向解析结果中的文件消息属性及冲突消息 ID 消歧后缀</li>
         * </ul>
         * </p>
         *
         * @return 导出媒体相对路径（如 {@code "files/chem_day1.pdf"}），未设置时返回 {@code null}
         */
        public String getExportMediaUrl()
        {
            return exportMediaUrl;
        }

        /**
         * 设置导出目录内媒体附件的相对 URL 路径。
         *
         * <p>核心逻辑：写入媒体附件在导出会话目录中的相对路径。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许为 {@code null} 或包含反斜杠（解析器通过 {@code normalizePath} 统一标准化为正斜杠）。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化（{@code POST /edu/record/structured-parse}）、{@code EduPrintExtraPaperAndWechatImportTest}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getExportMediaUrl()} 读取</li>
         * </ul>
         * </p>
         *
         * @param exportMediaUrl 导出媒体相对路径，允许为 {@code null}
         */
        public void setExportMediaUrl(String exportMediaUrl)
        {
            this.exportMediaUrl = exportMediaUrl;
        }

        /**
         * 获取相对于导出根目录的完整附件相对路径。
         *
         * <p>核心逻辑：优先返回前端已预计算好的完整附件相对路径；若为空，解析器将基于 {@code folder} 与 {@code exportMediaUrl} 自动拼接补齐。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；返回 {@code null} 或空白串时触发自动拼接兜底，二者均为空则保持为 {@code null}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
         *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无直接库表交互；透传至 {@code SourceMessage.attachmentRelativePath} 与 {@code PrintTaskItem.attachmentRelativePath}，供前端按路径读取本地导出文件并上传至学校服务器</li>
         *   <li>返回流向：直接返回至解析器设置 {@code SourceMessage.attachmentRelativePath}</li>
         * </ul>
         * </p>
         *
         * @return 相对于导出根目录的附件路径，未设置时返回 {@code null}
         */
        public String getAttachmentRelativePath()
        {
            return attachmentRelativePath;
        }

        /**
         * 设置相对于导出根目录的完整附件相对路径。
         *
         * <p>核心逻辑：写入预计算的导出根目录级附件相对路径。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许为 {@code null}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化（{@code POST /edu/record/structured-parse}）、{@code EduPrintExtraPaperAndWechatImportTest}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getAttachmentRelativePath()} 读取</li>
         * </ul>
         * </p>
         *
         * @param attachmentRelativePath 完整附件相对路径，允许为 {@code null}
         */
        public void setAttachmentRelativePath(String attachmentRelativePath)
        {
            this.attachmentRelativePath = attachmentRelativePath;
        }

        /**
         * 获取导出阶段媒体附件读取或复制失败的错误描述。
         *
         * <p>核心逻辑：读取导出工具或前端扫描本地目录时记录的附件异常信息，用于前端预警并触发附件缺失判定。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；返回非空白字符串时，解析器自动将对应 {@code SourceMessage.attachmentMissing} 置为 {@code true}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
         *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无直接库表交互；透传至 {@code SourceMessage.exportMediaError} 并在候选任务缺失附件时供前端提示</li>
         *   <li>返回流向：流向 {@code SourceMessage.exportMediaError} 及 {@code missing} 布尔判定</li>
         * </ul>
         * </p>
         *
         * @return 附件导出错误信息，无错误时返回 {@code null}
         */
        public String getExportMediaError()
        {
            return exportMediaError;
        }

        /**
         * 设置导出阶段媒体附件读取或复制失败的错误描述。
         *
         * <p>核心逻辑：写入导出附件失败原因。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许为 {@code null}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化（{@code POST /edu/record/structured-parse}）、{@code EduPrintExtraPaperAndWechatImportTest}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getExportMediaError()} 读取</li>
         * </ul>
         * </p>
         *
         * @param exportMediaError 附件导出错误信息，允许为 {@code null}
         */
        public void setExportMediaError(String exportMediaError)
        {
            this.exportMediaError = exportMediaError;
        }

        /**
         * 获取附件是否缺失的显式布尔标记。
         *
         * <p>核心逻辑：返回调用方已知的本地附件缺失状态，与 {@code exportMediaUrl} 是否为空、{@code exportMediaError} 是否非空共同决定最终附件缺失标识。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；下游采用 {@code Boolean.TRUE.equals(...)} 判真，{@code null} 等效于未显式标记缺失。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
         *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无直接库表交互；写入 {@code SourceMessage.attachmentMissing}，当附件缺失且无历史同名附件可复用时，前端引导用户手动补传或核对</li>
         *   <li>返回流向：流向文件消息解析分支中的 {@code missing} 计算</li>
         * </ul>
         * </p>
         *
         * @return {@code true} 表示明确缺失附件，{@code false} 或 {@code null} 表示未显式标记缺失
         */
        public Boolean getAttachmentMissing()
        {
            return attachmentMissing;
        }

        /**
         * 设置附件是否缺失的显式布尔标记。
         *
         * <p>核心逻辑：写入附件缺失状态标记。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许为 {@code null}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化（{@code POST /edu/record/structured-parse}）、{@code EduPrintExtraPaperAndWechatImportTest}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getAttachmentMissing()} 读取</li>
         * </ul>
         * </p>
         *
         * @param attachmentMissing 附件缺失标记，允许为 {@code null}
         */
        public void setAttachmentMissing(Boolean attachmentMissing)
        {
            this.attachmentMissing = attachmentMissing;
        }
    }

    /**
     * 微信导出复合消息结构化内容载荷 DTO
     *
     * <p>【所属分层】Entity/Domain/DTO/VO（静态内部请求 DTO）</p>
     * <p>【所属模块】doupi-edu（教务与文印管理模块）</p>
     * <p>【核心职责与功能定位】
     * 映射微信聊天记录导出数据（如 {@code messages.js} 中 {@code contentData} 节点）的嵌套复合消息结构，
     * 主要用于承载文件类消息的原始文件名（{@link #title}）以及引用回复消息的回复正文（{@link #content}）、
     * 被引用内容（{@link #quotedContent}）和被引用发送人（{@link #quotedSender}）。
     * </p>
     * <p>【依赖的核心组件与第三方库】JDK {@link Serializable}；由 Jackson 在反序列化 {@link MessageItem#contentData} 时自动装配。</p>
     * <p>【调用总览】
     * <ul>
     *   <li>上游调用方：{@link MessageItem#contentData}、{@code WechatExportStructuredParser#resolveFileTitle}、
     *       {@code WechatExportStructuredParser#resolveQuoteText}、{@code EduPrintExtraPaperAndWechatImportTest}</li>
     *   <li>下游交互：本类自身无外部依赖与库表交互；{@link #title} 与 {@link #content} 经解析器提取后进入
     *       {@code EduPrintOcrResult.SourceMessage} 及 {@code PrintTaskItem}，间接参与材料名匹配与文印参数抽取</li>
     * </ul>
     * </p>
     */
    public static class ContentData implements Serializable
    {
        /** Java 序列化版本 UID（无对应数据库字段） */
        private static final long serialVersionUID = 1L;

        /**
         * 复合消息子类型标识（对应微信导出 {@code contentData.type}，如文件、引用等子类型码或名称）。
         * <p>对应数据库字段：无直接映射（用于完整反序列化微信导出结构并保留原始元信息，当前后端主解析逻辑依据外层 {@link MessageItem#type} 分发）。</p>
         */
        private String type;

        /**
         * 复合消息标题（对于文件消息通常为原始文件名，如 {@code "高二化学周测A卷.pdf"}；对于引用消息可作为备选正文）。
         * <p>对应数据库字段：无直接映射（经解析后作为候选任务原文档名 {@code originalDocName} 与默认印刷名称 {@code edu_print_record.print_name}）。</p>
         * <p>解析优先级：文件消息仅次于 {@link MessageItem#fileTitle}；引用消息在 {@code content}/{@code quoteContent}/{@code contentData.content} 均为空时使用。</p>
         */
        private String title;

        /**
         * 复合消息正文文本（对于引用消息通常为本次新发出的回复文字，如 {@code "这个印50份双面"}）。
         * <p>对应数据库字段：无直接映射（引用消息在 {@link MessageItem#content} 与 {@link MessageItem#quoteContent} 均为空时读取本字段）。</p>
         */
        private String content;

        /**
         * 引用回复消息中被引用原消息的摘要文本（对应微信导出 {@code contentData.quotedContent}）。
         * <p>对应数据库字段：无直接映射（用于完整接收微信导出结构并保留引用上下文，当前解析器聚焦本次新发需求内容而不重复抽取被引用文本）。</p>
         */
        private String quotedContent;

        /**
         * 引用回复消息中被引用原消息的发送人名称（对应微信导出 {@code contentData.quotedSender}）。
         * <p>对应数据库字段：无直接映射（用于完整反序列化微信导出结构，保留原引用人信息）。</p>
         */
        private String quotedSender;

        /**
         * 获取复合消息子类型标识。
         *
         * <p>核心逻辑：返回微信导出 {@code contentData} 节点中的子类型字段。</p>
         * <p>事务/权限/校验：DTO 访问器不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；未提供时返回 {@code null}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 序列化/反序列化（{@code POST /edu/record/structured-parse}）、调试及扩展调用方</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无直接库表或外部服务交互</li>
         *   <li>返回流向：返回至调用方读取复合消息子类型元数据</li>
         * </ul>
         * </p>
         *
         * @return 复合消息子类型标识，未设置时返回 {@code null}
         */
        public String getType()
        {
            return type;
        }

        /**
         * 设置复合消息子类型标识。
         *
         * <p>核心逻辑：写入复合消息子类型字段。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许为 {@code null}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化（{@code POST /edu/record/structured-parse}）</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getType()} 读取</li>
         * </ul>
         * </p>
         *
         * @param type 复合消息子类型标识，允许为 {@code null}
         */
        public void setType(String type)
        {
            this.type = type;
        }

        /**
         * 获取复合消息标题（文件消息的原文件名）。
         *
         * <p>核心逻辑：为文件类消息提供原始文件名（当外层 {@link MessageItem#fileTitle} 为空时采用），并在引用类消息缺失正文时作为兜底文本。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；返回 {@code null} 或空白串时，{@code resolveFileTitle} 回退至 {@code MessageItem.content} 与 {@code "未命名文件"}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
         *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}
         *       → {@code WechatExportStructuredParser#resolveFileTitle} / {@code resolveQuoteText}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：提取后的文件名写入 {@code SourceMessage.fileName} 与 {@code PrintTaskItem.printName}，
         *       随后在 {@code EduOcrServiceImpl#checkExistingRecordsAndArrangeQueue} 中参与 {@code edu_print_record} 同名重复校验</li>
         *   <li>返回流向：返回至 {@code resolveFileTitle}/{@code resolveQuoteText} 作为文件名或引用文本候选</li>
         * </ul>
         * </p>
         *
         * @return 复合消息标题（文件名或引用标题），未设置时返回 {@code null}
         */
        public String getTitle()
        {
            return title;
        }

        /**
         * 设置复合消息标题（文件消息的原文件名）。
         *
         * <p>核心逻辑：写入文件原文件名或复合消息标题。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许为 {@code null}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化（{@code POST /edu/record/structured-parse}）、{@code EduPrintExtraPaperAndWechatImportTest}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getTitle()} 读取</li>
         * </ul>
         * </p>
         *
         * @param title 复合消息标题/原始文件名，允许为 {@code null}
         */
        public void setTitle(String title)
        {
            this.title = title;
        }

        /**
         * 获取复合消息正文文本。
         *
         * <p>核心逻辑：当引用类消息的外层 {@link MessageItem#content} 与 {@link MessageItem#quoteContent} 均为空时，读取本字段作为本次回复正文。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；返回 {@code null} 或空白串时，{@code resolveQuoteText} 继续回退读取 {@link #getTitle()} 与 {@code MessageItem.fileTitle}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse}
         *       → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse}
         *       → {@code WechatExportStructuredParser#resolveQuoteText}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无直接库表交互；提取出的文本写入 {@code SourceMessage.text} 并交由 {@code ChatPrefillParser#parse} 抽取打印需求</li>
         *   <li>返回流向：返回至 {@code resolveQuoteText} 作为引用回复正文候选</li>
         * </ul>
         * </p>
         *
         * @return 复合消息正文文本，未设置时返回 {@code null}
         */
        public String getContent()
        {
            return content;
        }

        /**
         * 设置复合消息正文文本。
         *
         * <p>核心逻辑：写入复合消息（如引用回复）的正文文本。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许为 {@code null}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化（{@code POST /edu/record/structured-parse}）、{@code EduPrintExtraPaperAndWechatImportTest}</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getContent()} 读取</li>
         * </ul>
         * </p>
         *
         * @param content 复合消息正文文本，允许为 {@code null}
         */
        public void setContent(String content)
        {
            this.content = content;
        }

        /**
         * 获取被引用原消息的内容摘要。
         *
         * <p>核心逻辑：返回引用回复消息中所引用的原始消息文本，用于保留完整导出数据结构。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；未提供时返回 {@code null}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 序列化/反序列化（{@code POST /edu/record/structured-parse}）、扩展解析或日志调试方</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无直接库表或外部服务交互</li>
         *   <li>返回流向：返回至调用方查看被引用原文</li>
         * </ul>
         * </p>
         *
         * @return 被引用原消息的内容摘要，未设置时返回 {@code null}
         */
        public String getQuotedContent()
        {
            return quotedContent;
        }

        /**
         * 设置被引用原消息的内容摘要。
         *
         * <p>核心逻辑：写入被引用原消息的文本摘要。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许为 {@code null}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化（{@code POST /edu/record/structured-parse}）</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getQuotedContent()} 读取</li>
         * </ul>
         * </p>
         *
         * @param quotedContent 被引用原消息内容摘要，允许为 {@code null}
         */
        public void setQuotedContent(String quotedContent)
        {
            this.quotedContent = quotedContent;
        }

        /**
         * 获取被引用原消息的发送人名称。
         *
         * <p>核心逻辑：返回引用回复消息中所引用原消息的发送人名称，用于保留导出上下文。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；未提供时返回 {@code null}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 序列化/反序列化（{@code POST /edu/record/structured-parse}）、扩展解析或日志调试方</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无直接库表或外部服务交互</li>
         *   <li>返回流向：返回至调用方读取原被引用消息发送人</li>
         * </ul>
         * </p>
         *
         * @return 被引用原消息的发送人名称，未设置时返回 {@code null}
         */
        public String getQuotedSender()
        {
            return quotedSender;
        }

        /**
         * 设置被引用原消息的发送人名称。
         *
         * <p>核心逻辑：写入被引用原消息的发送人名称。</p>
         * <p>事务/权限/校验：不涉及事务、权限校验与参数注解校验。</p>
         * <p>边界与异常：无主动抛出异常；允许为 {@code null}。</p>
         *
         * <p>【调用链路】
         * <ul>
         *   <li>上游调用方：Jackson 反序列化（{@code POST /edu/record/structured-parse}）</li>
         *   <li>内部依赖：无</li>
         *   <li>下游交互：无</li>
         *   <li>返回流向：无返回值，状态供 {@link #getQuotedSender()} 读取</li>
         * </ul>
         * </p>
         *
         * @param quotedSender 被引用原消息的发送人名称，允许为 {@code null}
         */
        public void setQuotedSender(String quotedSender)
        {
            this.quotedSender = quotedSender;
        }
    }
}
