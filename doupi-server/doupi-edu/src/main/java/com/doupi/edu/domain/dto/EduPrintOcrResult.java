package com.doupi.edu.domain.dto;

import java.io.Serializable;

/**
 * 教务文印微信截图 OCR 识别、聊天文本及微信导出目录结构化解析的统一预填结果 DTO。
 * <p>
 * 所属模块：doupi-edu（教务文印管理模块）<br>
 * 所属分层：Entity/Domain/DTO/VO（数据传输对象，不直接对应单张数据库表，承载解析链路与前端登记表单间的结构化预填载荷）
 * </p>
 *
 * <h3>核心职责与功能定位</h3>
 * <ul>
 *   <li>作为文印智能预填三大入口（微信截图离线 OCR、纯文本粘贴解析、微信导出目录结构化解析）的统一输出契约；</li>
 *   <li>兼容单任务顶层汇总字段（如 {@code printName}、{@code printCount}、{@code pageCount}、{@code paperType} 等）与多任务队列 {@link #taskList}，
 *       支持一次解析输出多天、多会话、多文件的拆解任务，并附带已登记/疑似重复状态与定位索引 {@link #firstUnregisteredIndex}；</li>
 *   <li>完整保留标准化源消息序列 {@link #messages} 及任务级字段证据映射，供前端对照聊天上下文逐条核对、补全未知项与关联附件。</li>
 * </ul>
 *
 * <h3>依赖核心组件与类库</h3>
 * <ul>
 *   <li>JDK 标准库：{@link java.io.Serializable}、{@link java.util.List}、{@link java.util.ArrayList}、{@link java.util.Map}；</li>
 *   <li>Jackson（由 Spring MVC {@code AjaxResult} 序列化时隐式使用，通过标准 JavaBean Getter/Setter 输出 JSON）。</li>
 * </ul>
 *
 * <h3>业务定位与适用场景</h3>
 * <ul>
 *   <li>管理后台/小程序文印登记页面上传微信聊天截图，通过 RapidOCR 与版面/拓扑解析生成表单预填数据；</li>
 *   <li>文印员直接复制粘贴微信聊天记录文本，快速抽取印刷份数、单双面、页数、纸张规格与材料名；</li>
 *   <li>导入本地微信导出目录（{@code messages.js} 解析后的结构化消息），跨多会话批量提取待印任务并结合历史表 {@code edu_print_record} 判重与复用原稿附件。</li>
 * </ul>
 *
 * <h3>【调用总览】</h3>
 * <ul>
 *   <li><b>上游调用方（HTTP 接口与服务层）</b>：
 *     <ul>
 *       <li>{@code EduPrintRecordController#ocrParse}（{@code POST /edu/record/ocr-parse}）→ {@code IEduOcrService#parseScreenshot} → {@code EduOcrServiceImpl#parseScreenshot}；</li>
 *       <li>{@code EduPrintRecordController#textParse}（{@code POST /edu/record/text-parse}）→ {@code IEduOcrService#extractInfoFromText} → {@code EduOcrServiceImpl#extractInfoFromText}；</li>
 *       <li>{@code EduPrintRecordController#structuredParse}（{@code POST /edu/record/structured-parse}）→ {@code IEduOcrService#parseStructuredMessages} → {@code EduOcrServiceImpl#parseStructuredMessages}；</li>
 *       <li>单元测试：{@code ChatPrefillRegressionTest}、{@code EduPrintExtraPaperAndWechatImportTest}、{@code OcrParseTest}。</li>
 *     </ul>
 *   </li>
 *   <li><b>内部构造与填充组件（OCR/文本解析管线）</b>：
 *     <ul>
 *       <li>{@code ChatMessageNormalizer#normalize}：将纯文本/OCR 清洗文本归一化为 {@link SourceMessage} 列表；</li>
 *       <li>{@code ChatPrefillParser#parse}：按确定性规则将消息与印刷指令绑定，生成 {@link PrintTaskItem} 清单、字段证据及人工复核原因；</li>
 *       <li>{@code WechatExportStructuredParser#parse}：按会话独立解析微信导出目录消息，汇总生成本 DTO；</li>
 *       <li>{@code EduPrintIntentExtractor#extract}：基于拓扑上下文抽取槽位并联动教师、班级与纸张耗材库填充本 DTO；</li>
 *       <li>{@code EduOcrServiceImpl#matchTeachersForTasks} / {@code checkExistingRecordsAndArrangeQueue}：查询 {@code edu_teacher} 与 {@code edu_print_record} 回填教师档案、判重标记与首个未登记索引。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游流向</b>：由 {@code EduPrintRecordController} 包装为 {@code AjaxResult} 返回 JSON 给前端预填表单，用户确认后经 {@code POST /edu/record} 或 {@code POST /edu/record/batch} 落库至 {@code edu_print_record}。</li>
 * </ul>
 */
public class EduPrintOcrResult implements Serializable 
{
    /** Java 序列化版本 UID，用于缓存或远程传输时保持反序列化兼容性 */
    private static final long serialVersionUID = 1L;

        /**
         * 标准化后的源聊天消息列表（按会话内时间及原始顺序排列）。
         * <p>
         * 非数据库持久化字段；用于在前端对照展示原始聊天上下文，并与 {@link PrintTaskItem#sourceMessageIds}、{@link PrintTaskItem#fieldEvidence}
         * 中的消息标识建立一对多证据索引。
         * </p>
         */
        private java.util.List<SourceMessage> messages;

        /**
         * 获取标准化后的源聊天消息列表。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter，不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：Jackson JSON 序列化器（响应 {@code POST /edu/record/ocr-parse}、{@code /text-parse}、{@code /structured-parse}）、单元测试 {@code ChatPrefillRegressionTest} / {@code EduPrintExtraPaperAndWechatImportTest}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无数据库或外部接口调用；</li>
         *   <li>返回流向：返回至接口 JSON 的 {@code data.messages} 字段供前端渲染聊天侧栏与证据高亮。</li>
         * </ul>
         *
         * @return 标准化后的源聊天消息列表；未设置时可能为 {@code null}，空输入时可为空列表
         */
        public java.util.List<SourceMessage> getMessages() { return messages; }

        /**
         * 设置标准化后的源聊天消息列表。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}、{@code WechatExportStructuredParser#parse}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无数据库或外部接口调用；</li>
         *   <li>返回流向：无返回值，写入当前实例的 {@link #messages} 字段。</li>
         * </ul>
         *
         * @param value 标准化源消息列表，允许传入空列表或 {@code null}
         */
        public void setMessages(java.util.List<SourceMessage> value) { this.messages = value; }

    /**
     * 标准化源聊天消息条目 DTO。
     * <p>
     * 所属模块：doupi-edu（教务文印管理模块）<br>
     * 所属分层：Entity/Domain/DTO/VO（嵌套数据传输对象）
     * </p>
     * <p>
     * 用于统一表示来自微信截图 OCR、纯文本粘贴以及微信导出目录（{@code messages.js}）的单条聊天消息，
     * 保留发送人、时间、消息语义类型、原始消息标识及本地导出附件元信息，作为后续意图绑定与证据溯源的最小颗粒度单元。
     * </p>
     *
     * <h3>【调用总览】</h3>
     * <ul>
     *   <li><b>上游构造方</b>：{@code ChatMessageNormalizer#normalize}、{@code WechatExportStructuredParser#parse}、{@code EduOcrServiceImpl#parseScreenshot}；</li>
     *   <li><b>消费方</b>：{@code ChatPrefillParser#parse}（按 {@code type}/{@code sender}/{@code time}/{@code fileName}/{@code exportMediaUrl} 等绑定打印任务与证据）、前端聊天上下文对照面板、单元测试。</li>
     * </ul>
     */
    public static class SourceMessage implements Serializable {
        /** Java 序列化版本 UID */
        private static final long serialVersionUID = 1L;

        /**
         * 当前解析批次内的消息局部唯一 ID（格式通常为 {@code "m0"}、{@code "m1"} 等递增编号）。
         * <p>
         * 非数据库字段；用于 {@link PrintTaskItem#sourceMessageIds} 与 {@link PrintTaskItem#fieldEvidence} 的内部引用键。
         * </p>
         */
        private String id;

        /**
         * 获取批次内消息局部唯一 ID。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse} / {@code create} / {@code evidence}、Jackson JSON 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：用于生成 {@link PrintTaskItem#taskId} 及记录证据索引。</li>
         * </ul>
         *
         * @return 消息局部 ID（如 {@code "m0"}），未赋值时为 {@code null}
         */
        public String getId() { return id; }

        /**
         * 设置批次内消息局部唯一 ID。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatMessageNormalizer#add}、{@code WechatExportStructuredParser#parse}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #id}。</li>
         * </ul>
         *
         * @param value 消息局部 ID（通常为 {@code "m" + 序号}）
         */
        public void setId(String value) { this.id = value; }

        /**
         * 消息发送人显示名称（如教师姓名、微信备注名或 {@code "我"}）。
         * <p>
         * 非数据库字段；在 {@code ChatPrefillParser} 中与会话 ID、日期共同作为上下文绑定键，在 {@code EduOcrServiceImpl#matchTeachersForTasks} 中用于匹配 {@code edu_teacher.teacher_name}。
         * </p>
         */
        private String sender;

        /**
         * 获取消息发送人显示名称。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse} / {@code create}、{@code WechatExportStructuredParser#parse}、Jackson 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：写入 {@link PrintTaskItem#sender} 并供前端展示发言人。</li>
         * </ul>
         *
         * @return 发送人名称；无发送人信封的纯文本场景下可能为 {@code null}
         */
        public String getSender() { return sender; }

        /**
         * 设置消息发送人显示名称。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatMessageNormalizer#add}、{@code WechatExportStructuredParser#parse}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #sender}。</li>
         * </ul>
         *
         * @param value 发送人显示名称，允许为 {@code null}
         */
        public void setSender(String value) { this.sender = value; }

        /**
         * 消息时间文本（结构化导出通常为 {@code "yyyy-MM-dd HH:mm:ss"}，OCR/粘贴场景可为 {@code "星期四 11:03"}、{@code "昨天 15:30"} 等）。
         * <p>
         * 非数据库字段；用于提取日期分桶并回填 {@link PrintTaskItem#timeSnippet}。
         * </p>
         */
        private String time;

        /**
         * 获取消息时间文本。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse} / {@code create}、{@code WechatExportStructuredParser#parse}、Jackson 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：用于任务按天分桶与前端时间线展示。</li>
         * </ul>
         *
         * @return 消息时间文本，未提取到时间时为 {@code null}
         */
        public String getTime() { return time; }

        /**
         * 设置消息时间文本。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatMessageNormalizer#add}、{@code WechatExportStructuredParser#parse}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #time}。</li>
         * </ul>
         *
         * @param value 消息时间字符串，允许为 {@code null}
         */
        public void setTime(String value) { this.time = value; }

        /**
         * 消息正文内容（文件消息通常规范化为 {@code "[文件] 文件名"}，非文本上下文消息可为 {@code "[引用消息]"} 或原始类型占位符）。
         * <p>
         * 非数据库字段；作为 {@code ChatPrefillParser} 解析印刷份数、单双面、页数、纸张和备注的核心文本输入。
         * </p>
         */
        private String text;

        /**
         * 获取消息正文内容。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code EduOcrServiceImpl#parseScreenshot}、{@code ChatPrefillParser#parse}、{@code WechatExportStructuredParser#parse}、Jackson 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：用于规则抽取与前端聊天记录展示。</li>
         * </ul>
         *
         * @return 消息正文文本，未设置时为 {@code null}
         */
        public String getText() { return text; }

        /**
         * 设置消息正文内容。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatMessageNormalizer#add}、{@code WechatExportStructuredParser#parse}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #text}。</li>
         * </ul>
         *
         * @param value 消息正文字符串
         */
        public void setText(String value) { this.text = value; }

        /**
         * 归一化后的消息语义类型枚举值。
         * <p>
         * 枚举取值说明：
         * <ul>
         *   <li>{@code "file"}：文件消息（待印刷材料载体，会创建或补全 {@link PrintTaskItem}）；</li>
         *   <li>{@code "text"}：普通文本/可解析引用文本消息（用于提取份数、单双面、页数等打印指令）；</li>
         *   <li>{@code "operator"}：文印经办人（“我”）在他人会话中的回复消息，解析指令时跳过以免误识别为新需求；</li>
         *   <li>{@code "context"}：图片、语音、空引用等非文本/非文件上下文消息，仅展示留痕不生成打印任务。</li>
         * </ul>
         * </p>
         */
        private String type;

        /**
         * 获取归一化后的消息语义类型。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}（按类型分派文件/指令/跳过逻辑）、Jackson 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：决定消息是否创建印刷任务或作为指令/噪音处理。</li>
         * </ul>
         *
         * @return 消息语义类型（{@code "file"} / {@code "text"} / {@code "operator"} / {@code "context"}）
         */
        public String getType() { return type; }

        /**
         * 设置归一化后的消息语义类型。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatMessageNormalizer#add}、{@code EduOcrServiceImpl#parseScreenshot}（标记经办人消息为 {@code "operator"}）、{@code WechatExportStructuredParser#parse}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #type}。</li>
         * </ul>
         *
         * @param value 消息语义类型（{@code "file"} / {@code "text"} / {@code "operator"} / {@code "context"}）
         */
        public void setType(String value) { this.type = value; }

        /**
         * 消息在当前消息列表中的 0 基顺序索引。
         * <p>
         * 非数据库字段；在 {@code ChatPrefillParser#parse} 中用于访问前后相邻消息（如 OCR 折行文件名拼接、前置打印指令探测）。
         * </p>
         */
        private int order;

        /**
         * 获取消息在列表中的 0 基顺序索引。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}（下标定位 {@code order - 1}、{@code order + 1} 相邻消息）、Jackson 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：用于相邻上下文回溯与前端顺序渲染。</li>
         * </ul>
         *
         * @return 0 基顺序索引
         */
        public int getOrder() { return order; }

        /**
         * 设置消息在列表中的 0 基顺序索引。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatMessageNormalizer#add}、{@code WechatExportStructuredParser#parse}（先设会话内序号，合并后重排全局序号）；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #order}。</li>
         * </ul>
         *
         * @param value 0 基非负顺序索引
         */
        public void setOrder(int value) { this.order = value; }

        /**
         * 来源微信导出会话唯一标识。
         * <p>
         * 对应数据库字段：{@code edu_print_record.source_conversation_id}（随任务最终落库，用于按会话维度判重与展示导出清单已登记状态）。
         * </p>
         */
        private String conversationId;

        /**
         * 获取来源微信导出会话唯一标识。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse} / {@code create}、Jackson 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：传递至 {@link PrintTaskItem#sourceConversationId} 并最终作为判重条件查询 {@code edu_print_record}。</li>
         * </ul>
         *
         * @return 微信会话 ID；非结构化导出场景（截图 OCR / 纯文本粘贴）通常为 {@code null}
         */
        public String getConversationId() { return conversationId; }

        /**
         * 设置来源微信导出会话唯一标识。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code WechatExportStructuredParser#parse}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #conversationId}。</li>
         * </ul>
         *
         * @param value 微信导出会话 ID
         */
        public void setConversationId(String value) { this.conversationId = value; }

        /**
         * 来源微信导出会话显示名称（如联系人备注名、群聊名称或 {@code "文件传输助手"}）。
         * <p>
         * 非数据库直接存储字段；在 {@code EduOcrServiceImpl#matchTeachersForTasks} 中作为候选名匹配系统教师档案 {@code edu_teacher}。
         * </p>
         */
        private String conversationName;

        /**
         * 获取来源微信导出会话显示名称。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse} / {@code create}、Jackson 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：回填至 {@link PrintTaskItem#sourceConversationName} 供教师自动匹配和前端展示。</li>
         * </ul>
         *
         * @return 会话显示名称，未提供时为 {@code null}
         */
        public String getConversationName() { return conversationName; }

        /**
         * 设置来源微信导出会话显示名称。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code WechatExportStructuredParser#parse}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #conversationName}。</li>
         * </ul>
         *
         * @param value 会话显示名称
         */
        public void setConversationName(String value) { this.conversationName = value; }

        /**
         * 稳定原始消息标识（与导入日期范围无关，由 {@code WechatExportStructuredParser#buildStableMessageId} 基于消息 ID、{@code serverId} 或时间戳生成）。
         * <p>
         * 对应数据库字段：{@code edu_print_record.source_message_id}（通过 {@link PrintTaskItem#sourceMessageId} 落库，实现跨批次导入的精确去重）。
         * </p>
         */
        private String rawMessageId;

        /**
         * 获取稳定原始消息标识。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}（聚合生成 {@link PrintTaskItem#sourceMessageId}）、Jackson 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：写入任务主消息标识，用于与 {@code edu_print_record.source_message_id} 比对是否已登记。</li>
         * </ul>
         *
         * @return 稳定原始消息标识，非微信导出场景通常为 {@code null}
         */
        public String getRawMessageId() { return rawMessageId; }

        /**
         * 设置稳定原始消息标识。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code WechatExportStructuredParser#parse}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #rawMessageId}。</li>
         * </ul>
         *
         * @param value 稳定原始消息标识
         */
        public void setRawMessageId(String value) { this.rawMessageId = value; }

        /**
         * 微信导出数据中的原始消息类型名称（如 {@code "文件"}、{@code "普通文本"}、{@code "引用消息"}、{@code "图片"} 等，保留供调试或扩展）。
         * <p>
         * 非数据库字段；与已归一化的 {@link #type} 区分。
         * </p>
         */
        private String rawType;

        /**
         * 获取微信导出的原始消息类型名称。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：Jackson JSON 序列化器及前端/调试端按需读取；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：输出至 JSON 载荷的 {@code rawType} 字段。</li>
         * </ul>
         *
         * @return 原始消息类型字符串，未赋值时为 {@code null}
         */
        public String getRawType() { return rawType; }

        /**
         * 设置微信导出的原始消息类型名称。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：结构化消息构建或反序列化调用方；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #rawType}。</li>
         * </ul>
         *
         * @param value 原始消息类型字符串
         */
        public void setRawType(String value) { this.rawType = value; }

        /**
         * 文件消息对应的原始文件名（含扩展名，如 {@code "期中试卷.docx"}）。
         * <p>
         * 非数据库直接字段；优先取自微信导出载荷的 {@code contentData.title}，供 {@code ChatPrefillParser} 生成 {@link PrintTaskItem#originalDocName} 与 {@link PrintTaskItem#printName}。
         * </p>
         */
        private String fileName;

        /**
         * 获取文件消息的原始文件名。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}（作为最高优先级文件名，避免对文本二次正则误切）、Jackson 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：用于填充 {@link PrintTaskItem#originalDocName} 和去后缀的 {@link PrintTaskItem#printName}。</li>
         * </ul>
         *
         * @return 原始文件名，非文件消息或未显式提供时为 {@code null}
         */
        public String getFileName() { return fileName; }

        /**
         * 设置文件消息的原始文件名。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code WechatExportStructuredParser#parse}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #fileName}。</li>
         * </ul>
         *
         * @param value 原始文件名（含扩展名）
         */
        public void setFileName(String value) { this.fileName = value; }

        /**
         * 微信本地导出目录中该文件消息对应的媒体相对路径（如 {@code "files/xxx.docx"}）。
         * <p>
         * 非数据库字段，严禁当作服务端已上传附件 URL 使用；前端依据此路径在用户选中的本地导出目录中定位原始文件并执行上传与页数分析。
         * </p>
         */
        private String exportMediaUrl;

        /**
         * 获取微信本地导出媒体相对路径。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}（判定任务附件状态为 {@code "ready"} 或 {@code "missing"}）、Jackson 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：传递至 {@link PrintTaskItem#exportMediaUrl} 供前端定位本地待上传文件。</li>
         * </ul>
         *
         * @return 导出媒体相对路径，非文件消息或导出缺失时为 {@code null}
         */
        public String getExportMediaUrl() { return exportMediaUrl; }

        /**
         * 设置微信本地导出媒体相对路径。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code WechatExportStructuredParser#parse}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #exportMediaUrl}。</li>
         * </ul>
         *
         * @param value 导出媒体相对路径
         */
        public void setExportMediaUrl(String value) { this.exportMediaUrl = value; }

        /**
         * 相对于微信导出根目录的完整附件相对路径（由会话目录 {@code folder} 与 {@link #exportMediaUrl} 规范化拼接而成）。
         * <p>
         * 非数据库字段；便于前端在多会话导出根目录句柄下直接按相对路径读取文件对象。
         * </p>
         */
        private String attachmentRelativePath;

        /**
         * 获取相对于微信导出根目录的附件相对路径。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}、Jackson 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：透传至 {@link PrintTaskItem#attachmentRelativePath} 供前端读取本地文件。</li>
         * </ul>
         *
         * @return 规范化后的附件相对路径，无附件时为 {@code null}
         */
        public String getAttachmentRelativePath() { return attachmentRelativePath; }

        /**
         * 设置相对于微信导出根目录的附件相对路径。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code WechatExportStructuredParser#parse}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #attachmentRelativePath}。</li>
         * </ul>
         *
         * @param value 相对于导出根目录的附件路径
         */
        public void setAttachmentRelativePath(String value) { this.attachmentRelativePath = value; }

        /**
         * 微信导出工具记录的媒体导出失败原因（如文件已过期、未下载等错误描述）。
         * <p>
         * 非数据库字段；非空时会导致 {@link #attachmentMissing} 置为 {@code true} 并在任务中标记附件缺失。
         * </p>
         */
        private String exportMediaError;

        /**
         * 获取媒体导出失败原因。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}、Jackson 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：透传至 {@link PrintTaskItem#exportMediaError} 并在前端提示附件缺失原因。</li>
         * </ul>
         *
         * @return 导出错误说明，无错误时为 {@code null}
         */
        public String getExportMediaError() { return exportMediaError; }

        /**
         * 设置媒体导出失败原因。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code WechatExportStructuredParser#parse}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #exportMediaError}。</li>
         * </ul>
         *
         * @param value 导出错误说明
         */
        public void setExportMediaError(String value) { this.exportMediaError = value; }

        /**
         * 文件消息的本地导出附件是否缺失标识（{@code true} 表示缺失或导出出错，{@code false} 表示导出文件就绪）。
         * <p>
         * 非数据库字段；在 {@code WechatExportStructuredParser#parse} 中综合显式标记、{@link #exportMediaUrl} 是否为空及 {@link #exportMediaError} 计算得出。
         * </p>
         */
        private Boolean attachmentMissing;

        /**
         * 获取附件是否缺失标识。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}（用于决定任务 {@code attachmentStatus} 与添加 {@code "附件缺失"} 复核原因）、Jackson 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：驱动前端提示文印员手动补传原稿文件。</li>
         * </ul>
         *
         * @return 附件是否缺失（{@code true} 缺失，{@code false} 就绪，非文件消息时为 {@code null}）
         */
        public Boolean getAttachmentMissing() { return attachmentMissing; }

        /**
         * 设置附件是否缺失标识。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code WechatExportStructuredParser#parse}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #attachmentMissing}。</li>
         * </ul>
         *
         * @param value 是否缺失标识，允许为 {@code null}
         */
        public void setAttachmentMissing(Boolean value) { this.attachmentMissing = value; }
    }


    /**
     * 原始 OCR 识别或汇总后的纯聊天文本内容。
     * <p>
     * 非数据库字段；在多会话导出解析时由各会话文本以空行拼接而成，供前端展开原文核对或调试回溯。
     * </p>
     */
    private String rawText;

    /**
     * 识别出的主时间戳片段（如 {@code "2026年09月15日 16:08"}、{@code "星期四 11:03"}）。
     * <p>
     * 非数据库直接字段（登记落库时映射换算为 {@code edu_print_record.print_time}）；当 {@link #taskList} 非空时默认同步首条任务的时间片段。
     * </p>
     */
    private String timeSnippet;

    /**
     * 提取或匹配到的年级名称（如 {@code "高一"}、{@code "初二"}、{@code "高三"}）。
     * <p>
     * 对应数据库字段：{@code edu_print_record.grade}（可结合 {@code edu_teacher.grade} / {@code edu_class.grade} 联动预填）。
     * </p>
     */
    private String grade;

    /**
     * 提取或匹配到的学科名称（如 {@code "数学"}、{@code "语文"}、{@code "英语"}）。
     * <p>
     * 非 {@code edu_print_record} 独立列（参考 {@code edu_teacher.subject}）；主要用于拼接材料名称、辅助匹配申请教师及前端展示。
     * </p>
     */
    private String subject;

    /**
     * 提取的印刷份数（单任务顶层汇总值，多任务时同步首条任务的份数）。
     * <p>
     * 对应数据库字段：{@code edu_print_record.print_count}；未明确识别时保持 {@code null}，由人工核对填写，禁止臆造默认值。
     * </p>
     */
    private Long printCount;

    /**
     * 提取的每份页数/张数（单任务顶层汇总值，多任务时同步首条任务的页数）。
     * <p>
     * 对应数据库字段：{@code edu_print_record.page_count}；若由页码范围（如 {@code "1-4页"}）推导则按 {@code end - start + 1} 计算。
     * </p>
     */
    private Long pageCount;

    /**
     * 印刷方式字典值（单任务顶层汇总值）。
     * <p>
     * 对应数据库字段：{@code edu_print_record.print_side}。<br>
     * 字典枚举值：{@code "1"} = 单页印刷（单面），{@code "2"} = 双页印刷（双面/正反面）；未识别时为 {@code null}。
     * </p>
     */
    private String printSide;

    /**
     * 印刷颜色类别（默认 {@code "黑白"}）。
     * <p>
     * 对应数据库字段：{@code edu_print_record.color_category}。<br>
     * 枚举值：{@code "黑白"} / {@code "彩色"}（历史兼容查询同时支持 {@code "1"} 对应黑白、{@code "2"} 对应彩色）。
     * </p>
     */
    private String colorCategory = "黑白";

    /**
     * 文印用途说明（如考试、练习、通知、会议材料等）。
     * <p>
     * 对应数据库字段：{@code edu_print_record.print_purpose}；同时通过 {@link #getPurpose()} / {@link #setPurpose(String)} 提供 {@code purpose} 别名兼容。
     * </p>
     */
    private String printPurpose;

    /**
     * 预计消耗总纸张数（不含模板用纸与预览用纸附加张数的估算值，双面按 {@code (pageCount + 1) / 2 * printCount} 折算）。
     * <p>
     * 对应数据库字段：{@code edu_print_record.total_pages}（最终落库总耗纸量以后端新增登记时按规则重算为准）。
     * </p>
     */
    private Long totalPages;

    /**
     * 提取的纸张规格类型。
     * <p>
     * 对应数据库字段：{@code edu_print_record.paper_type}。<br>
     * 常见枚举值：{@code "A3"}、{@code "A4"}、{@code "8K"}、{@code "16K"}（大写标准化）。
     * </p>
     */
    private String paperType;

    /**
     * 匹配到的库存用纸物品主键 ID。
     * <p>
     * 对应数据库字段：{@code edu_print_record.paper_goods_id}，关联 {@code edu_goods.goods_id}（分类 {@code category = "3"} 纸张耗材）。
     * </p>
     */
    private Long paperGoodsId;

    /**
     * 匹配到的库存用纸物品名称（冗余展示字段）。
     * <p>
     * 关联数据库字段：{@code edu_goods.goods_name}（对应 {@code EduPrintRecord.paperGoodsName}）。
     * </p>
     */
    private String paperGoodsName;

    /**
     * 匹配到的申请教师主键 ID。
     * <p>
     * 对应数据库字段：{@code edu_print_record.teacher_id}，关联 {@code edu_teacher.teacher_id}（或 {@code sys_user.user_id}）；仅在唯一匹配时自动填充。
     * </p>
     */
    private Long teacherId;

    /**
     * 匹配到的申请教师姓名（冗余展示字段）。
     * <p>
     * 关联数据库字段：{@code edu_teacher.teacher_name} / {@code sys_user.nick_name}（对应 {@code EduPrintRecord.teacherName}）。
     * </p>
     */
    private String teacherName;

    /**
     * 匹配或提取的班级主键 ID。
     * <p>
     * 对应数据库字段：{@code edu_print_record.class_id}，关联 {@code edu_class.class_id}。
     * </p>
     */
    private Long classId;

    /**
     * 匹配或提取的班级名称。
     * <p>
     * 对应数据库字段：{@code edu_print_record.class_name}，关联 {@code edu_class.class_name}。
     * </p>
     */
    private String className;

    /**
     * 自动提取或拼接的印刷材料名称（顶层主名称，多任务时同步首条任务的 {@link PrintTaskItem#printName}）。
     * <p>
     * 对应数据库字段：{@code edu_print_record.print_name}。
     * </p>
     */
    private String printName;

    /**
     * 特殊装订、排版、页码范围或取消提示等备注说明。
     * <p>
     * 对应数据库字段：{@code edu_print_record.remark}；多条指令说明之间以中文分号 {@code "；"} 拼接。
     * </p>
     */
    private String remark;

    /**
     * 识别出的所有相关文档/材料原始文件名列表（支持一次发送多个文档的场景，默认初始化为空列表以避免空指针）。
     * <p>
     * 非数据库字段；在 {@code ChatPrefillParser} 和 {@code WechatExportStructuredParser} 中由 {@link #taskList} 的非空 {@code originalDocName} 汇聚而成。
     * </p>
     */
    private java.util.List<String> documentList = new java.util.ArrayList<>();

    /**
     * 申请教师是否已在教职工档案库中唯一匹配确认（默认 {@code false}；为 {@code false} 时前端提示文印员手动选择教师或填写申请学生）。
     * <p>
     * 非数据库字段；防止同名多教师或外部群昵称导致误绑定申请教师。
     * </p>
     */
    private Boolean teacherMatched = false;

    /**
     * 本次 OCR / 文本 / 结构化解析是否成功识别出有效印刷任务或完成识别（默认 {@code true}；无打印需求、空文件或 OCR 异常时置为 {@code false}）。
     * <p>
     * 非数据库字段；供前端区分“正常预填”“未发现打印需求”与“识别异常”。
     * </p>
     */
    private Boolean success = true;

    /**
     * 面向前端展示的识别结果提示或异常错误消息（如 {@code "请对照当天聊天逐条核对，未知信息已留空"}、{@code "未发现打印需求或材料"}）。
     * <p>
     * 非数据库字段。
     * </p>
     */
    private String msg;

    public String getRawText() {
        return rawText;
    }

    public void setRawText(String rawText) {
        this.rawText = rawText;
    }

    public String getTimeSnippet() {
        return timeSnippet;
    }

    public void setTimeSnippet(String timeSnippet) {
        this.timeSnippet = timeSnippet;
    }

    public String getGrade() {
        return grade;
    }

    public void setGrade(String grade) {
        this.grade = grade;
    }

    public String getSubject() {
        return subject;
    }

    public void setSubject(String subject) {
        this.subject = subject;
    }

    public Long getPrintCount() {
        return printCount;
    }

    public void setPrintCount(Long printCount) {
        this.printCount = printCount;
    }

    public Long getPageCount() {
        return pageCount;
    }

    public void setPageCount(Long pageCount) {
        this.pageCount = pageCount;
    }

    public String getPrintSide() {
        return printSide;
    }

    public void setPrintSide(String printSide) {
        this.printSide = printSide;
    }

    public Long getTotalPages() {
        return totalPages;
    }

    public void setTotalPages(Long totalPages) {
        this.totalPages = totalPages;
    }

    public String getPaperType() {
        return paperType;
    }

    public void setPaperType(String paperType) {
        this.paperType = paperType;
    }

    public Long getPaperGoodsId() {
        return paperGoodsId;
    }

    public void setPaperGoodsId(Long paperGoodsId) {
        this.paperGoodsId = paperGoodsId;
    }

    public String getPaperGoodsName() {
        return paperGoodsName;
    }

    public void setPaperGoodsName(String paperGoodsName) {
        this.paperGoodsName = paperGoodsName;
    }

    public Long getTeacherId() {
        return teacherId;
    }

    public void setTeacherId(Long teacherId) {
        this.teacherId = teacherId;
    }

    public String getTeacherName() {
        return teacherName;
    }

    public void setTeacherName(String teacherName) {
        this.teacherName = teacherName;
    }

    public Long getClassId() {
        return classId;
    }

    public void setClassId(Long classId) {
        this.classId = classId;
    }

    public String getClassName() {
        return className;
    }

    public void setClassName(String className) {
        this.className = className;
    }

    public String getPrintName() {
        return printName;
    }

    public void setPrintName(String printName) {
        this.printName = printName;
    }

    public String getColorCategory() {
        return colorCategory != null ? colorCategory : "黑白";
    }

    public void setColorCategory(String colorCategory) {
        this.colorCategory = colorCategory;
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
        this.printPurpose = purpose;
    }

    public String getRemark() {
        return remark;
    }

    public void setRemark(String remark) {
        this.remark = remark;
    }

    public Boolean getSuccess() {
        return success;
    }

    public void setSuccess(Boolean success) {
        this.success = success;
    }

    public String getMsg() {
        return msg;
    }

    public void setMsg(String msg) {
        this.msg = msg;
    }

    public java.util.List<String> getDocumentList() {
        return documentList;
    }

    public void setDocumentList(java.util.List<String> documentList) {
        this.documentList = documentList;
    }

    public Boolean getTeacherMatched() {
        return teacherMatched;
    }

    public void setTeacherMatched(Boolean teacherMatched) {
        this.teacherMatched = teacherMatched;
    }

    public java.util.List<PrintTaskItem> getTaskList() {
        return taskList;
    }

    public void setTaskList(java.util.List<PrintTaskItem> taskList) {
        this.taskList = taskList;
    }

    public Integer getFirstUnregisteredIndex() {
        return firstUnregisteredIndex;
    }

    public void setFirstUnregisteredIndex(Integer firstUnregisteredIndex) {
        this.firstUnregisteredIndex = firstUnregisteredIndex;
    }

    /** 识别出的所有多任务/多天印刷任务清单 */
    private java.util.List<PrintTaskItem> taskList = new java.util.ArrayList<>();

    /** 首个未登记任务的索引（若全部已登记，为 -1） */
    private Integer firstUnregisteredIndex = 0;

    /**
     * 单个印刷任务项（用于多天记录、多文件多次印刷的分解与排重）
     */
    public static class PrintTaskItem implements Serializable 
    {
        private static final long serialVersionUID = 1L;

        private String taskId;
        public String getTaskId() { return taskId; }
        public void setTaskId(String value) { this.taskId = value; }
        private String sender;
        public String getSender() { return sender; }
        public void setSender(String value) { this.sender = value; }
        private java.util.List<String> sourceMessageIds;
        public java.util.List<String> getSourceMessageIds() { return sourceMessageIds; }
        public void setSourceMessageIds(java.util.List<String> value) { this.sourceMessageIds = value; }
        private java.util.Map<String, java.util.List<String>> fieldEvidence;
        public java.util.Map<String, java.util.List<String>> getFieldEvidence() { return fieldEvidence; }
        public void setFieldEvidence(java.util.Map<String, java.util.List<String>> value) { this.fieldEvidence = value; }
        private java.util.List<String> reviewReasons;
        public java.util.List<String> getReviewReasons() { return reviewReasons; }
        public void setReviewReasons(java.util.List<String> value) { this.reviewReasons = value; }
        private String attachmentStatus;
        public String getAttachmentStatus() { return attachmentStatus; }
        public void setAttachmentStatus(String value) { this.attachmentStatus = value; }
        private String sourceConversationId;
        public String getSourceConversationId() { return sourceConversationId; }
        public void setSourceConversationId(String value) { this.sourceConversationId = value; }
        private String sourceConversationName;
        public String getSourceConversationName() { return sourceConversationName; }
        public void setSourceConversationName(String value) { this.sourceConversationName = value; }
        private String sourceMessageId;
        public String getSourceMessageId() { return sourceMessageId; }
        public void setSourceMessageId(String value) { this.sourceMessageId = value; }
        private String exportMediaUrl;
        public String getExportMediaUrl() { return exportMediaUrl; }
        public void setExportMediaUrl(String value) { this.exportMediaUrl = value; }
        /** 已上传到服务器的附件地址（严禁与微信本地导出相对路径 exportMediaUrl 共用字段，防止前端误判已上传而跳过上传） */
        private String attachment;
        public String getAttachment() { return attachment; }
        public void setAttachment(String value) { this.attachment = value; }
        private String attachmentRelativePath;
        public String getAttachmentRelativePath() { return attachmentRelativePath; }
        public void setAttachmentRelativePath(String value) { this.attachmentRelativePath = value; }
        private String exportMediaError;
        public String getExportMediaError() { return exportMediaError; }
        public void setExportMediaError(String value) { this.exportMediaError = value; }
        private Boolean skipped = false;
        public Boolean getSkipped() { return skipped; }
        public void setSkipped(Boolean value) { this.skipped = value; }
        private Boolean reprintConfirmed = false;
        public Boolean getReprintConfirmed() { return reprintConfirmed; }
        public void setReprintConfirmed(Boolean value) { this.reprintConfirmed = value; }
        /** 纯净印刷材料名称（已剔除科目、年级） */
        private String printName;

        /** 原始文档文件名（如 作文训练（2）.doc） */
        private String originalDocName;

        /** 对话中的时间线/时间戳标识（如 "星期四 11:03"、"昨天 15:30"） */
        private String timeSnippet;

        /** 申请教师ID */
        private Long teacherId;

        /** 申请教师姓名 */
        private String teacherName;

        /** 教师是否匹配成功 */
        private Boolean teacherMatched = false;

        /** 年级 */
        private String grade;

        /** 科目 */
        private String subject;

        /** 班级ID */
        private Long classId;

        /** 班级名称 */
        private String className;

        /** 印刷份数 */
        private Long printCount;

        /** 每份页数 */
        private Long pageCount;

        /** 印刷方式（1单页印刷 2双页印刷） */
        private String printSide;

        /** 颜色类别（黑白 / 彩色） */
        private String colorCategory = "黑白";

        /** 文印用途 */
        private String printPurpose;

        /** 纸张类型 */
        private String paperType;

        /** 纸张物品ID */
        private Long paperGoodsId;

        /** 纸张物品名称 */
        private String paperGoodsName;

        /** 是否已经在数据库已有数据中登记过 */
        private Boolean alreadyRegistered = false;

        /** 已登记的印刷单据ID */
        private Long existingPrintId;

        /** 已登记单据的状态或时间说明 */
        private String existingRecordDesc;

        public String getPrintName() {
            return printName;
        }

        public void setPrintName(String printName) {
            this.printName = printName;
        }

        public String getOriginalDocName() {
            return originalDocName;
        }

        public void setOriginalDocName(String originalDocName) {
            this.originalDocName = originalDocName;
        }

        public String getTimeSnippet() {
            return timeSnippet;
        }

        public void setTimeSnippet(String timeSnippet) {
            this.timeSnippet = timeSnippet;
        }

        public Long getTeacherId() {
            return teacherId;
        }

        public void setTeacherId(Long teacherId) {
            this.teacherId = teacherId;
        }

        public String getTeacherName() {
            return teacherName;
        }

        public void setTeacherName(String teacherName) {
            this.teacherName = teacherName;
        }

        public Boolean getTeacherMatched() {
            return teacherMatched;
        }

        public void setTeacherMatched(Boolean teacherMatched) {
            this.teacherMatched = teacherMatched;
        }

        public String getGrade() {
            return grade;
        }

        public void setGrade(String grade) {
            this.grade = grade;
        }

        public String getSubject() {
            return subject;
        }

        public void setSubject(String subject) {
            this.subject = subject;
        }

        public Long getClassId() {
            return classId;
        }

        public void setClassId(Long classId) {
            this.classId = classId;
        }

        public String getClassName() {
            return className;
        }

        public void setClassName(String className) {
            this.className = className;
        }

        public Long getPrintCount() {
            return printCount;
        }

        public void setPrintCount(Long printCount) {
            this.printCount = printCount;
        }

        public Long getPageCount() {
            return pageCount;
        }

        public void setPageCount(Long pageCount) {
            this.pageCount = pageCount;
        }

        public String getPrintSide() {
            return printSide;
        }

        public void setPrintSide(String printSide) {
            this.printSide = printSide;
        }

        public String getPaperType() {
            return paperType;
        }

        public void setPaperType(String paperType) {
            this.paperType = paperType;
        }

        public Long getPaperGoodsId() {
            return paperGoodsId;
        }

        public void setPaperGoodsId(Long paperGoodsId) {
            this.paperGoodsId = paperGoodsId;
        }

        public String getPaperGoodsName() {
            return paperGoodsName;
        }

        public void setPaperGoodsName(String paperGoodsName) {
            this.paperGoodsName = paperGoodsName;
        }

        public Boolean getAlreadyRegistered() {
            return alreadyRegistered;
        }

        public void setAlreadyRegistered(Boolean alreadyRegistered) {
            this.alreadyRegistered = alreadyRegistered;
        }

        public Long getExistingPrintId() {
            return existingPrintId;
        }

        public void setExistingPrintId(Long existingPrintId) {
            this.existingPrintId = existingPrintId;
        }

        /** 特殊装订与排版备注说明 */
        private String remark;

        public String getRemark() {
            return remark;
        }

        public void setRemark(String remark) {
            this.remark = remark;
        }

        public String getExistingRecordDesc() {
            return existingRecordDesc;
        }

        public void setExistingRecordDesc(String existingRecordDesc) {
            this.existingRecordDesc = existingRecordDesc;
        }

        public String getColorCategory() {
            return colorCategory != null ? colorCategory : "黑白";
        }

        public void setColorCategory(String colorCategory) {
            this.colorCategory = colorCategory;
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
            this.printPurpose = purpose;
        }
    }
}
