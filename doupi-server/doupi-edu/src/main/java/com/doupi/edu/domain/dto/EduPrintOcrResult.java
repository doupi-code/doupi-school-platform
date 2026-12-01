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

    /**
     * 获取原始 OCR 识别或汇总后的纯聊天文本内容。
     * <p>
     * 事务/权限/校验：无（纯 DTO Getter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：Jackson 序列化器（接口响应）、单元测试 {@code OcrParseTest} / {@code ChatPrefillRegressionTest}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：输出至响应 JSON 的 {@code data.rawText}，供前端原文对照或排障展示。</li>
     * </ul>
     *
     * @return 原始文本内容，未设置时为 {@code null}
     */
    public String getRawText() {
        return rawText;
    }

    /**
     * 设置原始 OCR 识别或汇总后的纯聊天文本内容。
     * <p>
     * 事务/权限/校验：无（纯 DTO Setter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code ChatPrefillParser#parse}、{@code WechatExportStructuredParser#parse}、{@code EduPrintIntentExtractor#extract}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：无返回值，写入 {@link #rawText}。</li>
     * </ul>
     *
     * @param rawText 原始文本字符串
     */
    public void setRawText(String rawText) {
        this.rawText = rawText;
    }

    /**
     * 获取识别出的主时间戳片段。
     * <p>
     * 事务/权限/校验：无（纯 DTO Getter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：Jackson 序列化器、单元测试 {@code OcrParseTest}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：输出至响应 JSON 的 {@code data.timeSnippet}，供前端预填参考时间。</li>
     * </ul>
     *
     * @return 时间戳片段字符串，未提取到时为 {@code null}
     */
    public String getTimeSnippet() {
        return timeSnippet;
    }

    /**
     * 设置识别出的主时间戳片段。
     * <p>
     * 事务/权限/校验：无（纯 DTO Setter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code ChatPrefillParser#parse}、{@code WechatExportStructuredParser#parse}、{@code EduPrintIntentExtractor#extract}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：无返回值，写入 {@link #timeSnippet}。</li>
     * </ul>
     *
     * @param timeSnippet 时间戳片段字符串
     */
    public void setTimeSnippet(String timeSnippet) {
        this.timeSnippet = timeSnippet;
    }

    /**
     * 获取提取或匹配到的年级名称。
     * <p>
     * 事务/权限/校验：无（纯 DTO Getter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code EduPrintIntentExtractor}（内部辅助匹配与任务组装）、Jackson 序列化器、单元测试；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：输出至响应 JSON 的 {@code data.grade}，预填登记表单年级字段（最终落库 {@code edu_print_record.grade}）。</li>
     * </ul>
     *
     * @return 年级名称（如 {@code "高一"}），未提取到时为 {@code null}
     */
    public String getGrade() {
        return grade;
    }

    /**
     * 设置提取或匹配到的年级名称。
     * <p>
     * 事务/权限/校验：无（纯 DTO Setter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code EduPrintIntentExtractor#extract} 及教师/班级联动方法；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：无返回值，写入 {@link #grade}。</li>
     * </ul>
     *
     * @param grade 年级名称
     */
    public void setGrade(String grade) {
        this.grade = grade;
    }

    /**
     * 获取提取或匹配到的学科名称。
     * <p>
     * 事务/权限/校验：无（纯 DTO Getter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code EduPrintIntentExtractor}（拼接材料名与教师消歧）、Jackson 序列化器、单元测试；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：输出至响应 JSON 的 {@code data.subject}。</li>
     * </ul>
     *
     * @return 学科名称（如 {@code "数学"}），未识别时为 {@code null}
     */
    public String getSubject() {
        return subject;
    }

    /**
     * 设置提取或匹配到的学科名称。
     * <p>
     * 事务/权限/校验：无（纯 DTO Setter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code EduPrintIntentExtractor#extract}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：无返回值，写入 {@link #subject}。</li>
     * </ul>
     *
     * @param subject 学科名称
     */
    public void setSubject(String subject) {
        this.subject = subject;
    }

    /**
     * 获取顶层汇总的印刷份数。
     * <p>
     * 事务/权限/校验：无（纯 DTO Getter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code EduPrintIntentExtractor#extract}（计算 {@link #totalPages}）、Jackson 序列化器、单元测试；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：输出至响应 JSON 的 {@code data.printCount}，预填表单份数字段（最终落库 {@code edu_print_record.print_count}）。</li>
     * </ul>
     *
     * @return 印刷份数，未识别时为 {@code null}
     */
    public Long getPrintCount() {
        return printCount;
    }

    /**
     * 设置顶层汇总的印刷份数。
     * <p>
     * 事务/权限/校验：无（纯 DTO Setter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code ChatPrefillParser#parse}、{@code WechatExportStructuredParser#parse}、{@code EduPrintIntentExtractor#extract}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：无返回值，写入 {@link #printCount}。</li>
     * </ul>
     *
     * @param printCount 印刷份数（正整数，未知时传 {@code null}）
     */
    public void setPrintCount(Long printCount) {
        this.printCount = printCount;
    }

    /**
     * 获取顶层汇总的每份页数/张数。
     * <p>
     * 事务/权限/校验：无（纯 DTO Getter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code EduPrintIntentExtractor#extract}、Jackson 序列化器、单元测试；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：输出至响应 JSON 的 {@code data.pageCount}，预填表单页数字段（最终落库 {@code edu_print_record.page_count}）。</li>
     * </ul>
     *
     * @return 每份页数，未识别时为 {@code null}
     */
    public Long getPageCount() {
        return pageCount;
    }

    /**
     * 设置顶层汇总的每份页数/张数。
     * <p>
     * 事务/权限/校验：无（纯 DTO Setter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code ChatPrefillParser#parse}、{@code WechatExportStructuredParser#parse}、{@code EduPrintIntentExtractor#extract}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：无返回值，写入 {@link #pageCount}。</li>
     * </ul>
     *
     * @param pageCount 每份页数（正整数，未知时传 {@code null}）
     */
    public void setPageCount(Long pageCount) {
        this.pageCount = pageCount;
    }

    /**
     * 获取顶层汇总的印刷方式字典值。
     * <p>
     * 事务/权限/校验：无（纯 DTO Getter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code EduPrintIntentExtractor}、Jackson 序列化器、单元测试；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：输出至响应 JSON 的 {@code data.printSide}，预填表单单双面字段（最终落库 {@code edu_print_record.print_side}）。</li>
     * </ul>
     *
     * @return 印刷方式（{@code "1"} 单页印刷，{@code "2"} 双页印刷，未知时为 {@code null}）
     */
    public String getPrintSide() {
        return printSide;
    }

    /**
     * 设置顶层汇总的印刷方式字典值。
     * <p>
     * 事务/权限/校验：无（纯 DTO Setter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code ChatPrefillParser#parse}、{@code WechatExportStructuredParser#parse}、{@code EduPrintIntentExtractor#extract}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：无返回值，写入 {@link #printSide}。</li>
     * </ul>
     *
     * @param printSide 印刷方式（{@code "1"} 单页印刷，{@code "2"} 双页印刷，允许 {@code null}）
     */
    public void setPrintSide(String printSide) {
        this.printSide = printSide;
    }

    /**
     * 获取预计消耗总纸张数。
     * <p>
     * 事务/权限/校验：无（纯 DTO Getter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：Jackson 序列化器、单元测试；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：输出至响应 JSON 的 {@code data.totalPages} 供前端预览耗纸估算。</li>
     * </ul>
     *
     * @return 预计消耗总纸张数，未计算时为 {@code null}
     */
    public Long getTotalPages() {
        return totalPages;
    }

    /**
     * 设置预计消耗总纸张数。
     * <p>
     * 事务/权限/校验：无（纯 DTO Setter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code EduPrintIntentExtractor#extract}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：无返回值，写入 {@link #totalPages}。</li>
     * </ul>
     *
     * @param totalPages 预计消耗总纸张数
     */
    public void setTotalPages(Long totalPages) {
        this.totalPages = totalPages;
    }

    /**
     * 获取提取的纸张规格类型。
     * <p>
     * 事务/权限/校验：无（纯 DTO Getter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code EduPrintIntentExtractor}（联动匹配库存纸张耗材）、Jackson 序列化器、单元测试；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：输出至响应 JSON 的 {@code data.paperType}，预填表单纸张规格（最终落库 {@code edu_print_record.paper_type}）。</li>
     * </ul>
     *
     * @return 纸张规格（如 {@code "A4"}、{@code "A3"}、{@code "8K"}、{@code "16K"}），未知时为 {@code null}
     */
    public String getPaperType() {
        return paperType;
    }

    /**
     * 设置提取的纸张规格类型。
     * <p>
     * 事务/权限/校验：无（纯 DTO Setter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code ChatPrefillParser#parse}、{@code WechatExportStructuredParser#parse}、{@code EduPrintIntentExtractor#extract}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：无返回值，写入 {@link #paperType}。</li>
     * </ul>
     *
     * @param paperType 纸张规格类型
     */
    public void setPaperType(String paperType) {
        this.paperType = paperType;
    }

    /**
     * 获取匹配到的用纸物品主键 ID。
     * <p>
     * 事务/权限/校验：无（纯 DTO Getter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code EduPrintIntentExtractor}（构建子任务默认纸张 ID）、Jackson 序列化器；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：输出至响应 JSON 的 {@code data.paperGoodsId}（最终关联 {@code edu_print_record.paper_goods_id} / {@code edu_goods.goods_id}）。</li>
     * </ul>
     *
     * @return 用纸物品 ID，未匹配到库存物品时为 {@code null}
     */
    public Long getPaperGoodsId() {
        return paperGoodsId;
    }

    /**
     * 设置匹配到的用纸物品主键 ID。
     * <p>
     * 事务/权限/校验：无（纯 DTO Setter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code EduPrintIntentExtractor#matchPaperGoods}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：无返回值，写入 {@link #paperGoodsId}。</li>
     * </ul>
     *
     * @param paperGoodsId 用纸物品 ID
     */
    public void setPaperGoodsId(Long paperGoodsId) {
        this.paperGoodsId = paperGoodsId;
    }

    /**
     * 获取匹配到的用纸物品名称。
     * <p>
     * 事务/权限/校验：无（纯 DTO Getter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code EduPrintIntentExtractor}、Jackson 序列化器；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：输出至响应 JSON 的 {@code data.paperGoodsName} 供前端下拉框回显。</li>
     * </ul>
     *
     * @return 用纸物品名称，未匹配时为 {@code null}
     */
    public String getPaperGoodsName() {
        return paperGoodsName;
    }

    /**
     * 设置匹配到的用纸物品名称。
     * <p>
     * 事务/权限/校验：无（纯 DTO Setter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code EduPrintIntentExtractor#matchPaperGoods}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：无返回值，写入 {@link #paperGoodsName}。</li>
     * </ul>
     *
     * @param paperGoodsName 用纸物品名称
     */
    public void setPaperGoodsName(String paperGoodsName) {
        this.paperGoodsName = paperGoodsName;
    }

    /**
     * 获取匹配到的申请教师主键 ID。
     * <p>
     * 事务/权限/校验：无（纯 DTO Getter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code EduPrintIntentExtractor}、Jackson 序列化器、单元测试；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：输出至响应 JSON 的 {@code data.teacherId}（最终落库 {@code edu_print_record.teacher_id}）。</li>
     * </ul>
     *
     * @return 申请教师 ID，未唯一匹配时为 {@code null}
     */
    public Long getTeacherId() {
        return teacherId;
    }

    /**
     * 设置匹配到的申请教师主键 ID。
     * <p>
     * 事务/权限/校验：无（纯 DTO Setter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code EduPrintIntentExtractor#matchTeacher}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：无返回值，写入 {@link #teacherId}。</li>
     * </ul>
     *
     * @param teacherId 申请教师 ID
     */
    public void setTeacherId(Long teacherId) {
        this.teacherId = teacherId;
    }

    /**
     * 获取匹配到的申请教师姓名。
     * <p>
     * 事务/权限/校验：无（纯 DTO Getter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code EduPrintIntentExtractor}、Jackson 序列化器、单元测试；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：输出至响应 JSON 的 {@code data.teacherName} 供前端回显。</li>
     * </ul>
     *
     * @return 申请教师姓名，未匹配时为 {@code null}
     */
    public String getTeacherName() {
        return teacherName;
    }

    /**
     * 设置匹配到的申请教师姓名。
     * <p>
     * 事务/权限/校验：无（纯 DTO Setter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code EduPrintIntentExtractor#matchTeacher}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：无返回值，写入 {@link #teacherName}。</li>
     * </ul>
     *
     * @param teacherName 申请教师姓名
     */
    public void setTeacherName(String teacherName) {
        this.teacherName = teacherName;
    }

    /**
     * 获取匹配或提取的班级主键 ID。
     * <p>
     * 事务/权限/校验：无（纯 DTO Getter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code EduPrintIntentExtractor}、Jackson 序列化器；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：输出至响应 JSON 的 {@code data.classId}（最终落库 {@code edu_print_record.class_id}）。</li>
     * </ul>
     *
     * @return 班级 ID，未匹配到班级库记录时为 {@code null}
     */
    public Long getClassId() {
        return classId;
    }

    /**
     * 设置匹配或提取的班级主键 ID。
     * <p>
     * 事务/权限/校验：无（纯 DTO Setter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code EduPrintIntentExtractor#matchClass}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：无返回值，写入 {@link #classId}。</li>
     * </ul>
     *
     * @param classId 班级 ID
     */
    public void setClassId(Long classId) {
        this.classId = classId;
    }

    /**
     * 获取匹配或提取的班级名称。
     * <p>
     * 事务/权限/校验：无（纯 DTO Getter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code EduPrintIntentExtractor}、Jackson 序列化器；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：输出至响应 JSON 的 {@code data.className}（最终落库 {@code edu_print_record.class_name}）。</li>
     * </ul>
     *
     * @return 班级名称，未识别时为 {@code null}
     */
    public String getClassName() {
        return className;
    }

    /**
     * 设置匹配或提取的班级名称。
     * <p>
     * 事务/权限/校验：无（纯 DTO Setter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code EduPrintIntentExtractor#matchClass}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：无返回值，写入 {@link #className}。</li>
     * </ul>
     *
     * @param className 班级名称
     */
    public void setClassName(String className) {
        this.className = className;
    }

    /**
     * 获取顶层主印刷材料名称。
     * <p>
     * 事务/权限/校验：无（纯 DTO Getter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code EduPrintIntentExtractor#extract}（判空兜底检查）、Jackson 序列化器、单元测试；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：输出至响应 JSON 的 {@code data.printName}（最终落库 {@code edu_print_record.print_name}）。</li>
     * </ul>
     *
     * @return 印刷材料名称，未识别时为 {@code null}
     */
    public String getPrintName() {
        return printName;
    }

    /**
     * 设置顶层主印刷材料名称。
     * <p>
     * 事务/权限/校验：无（纯 DTO Setter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code ChatPrefillParser#parse}、{@code WechatExportStructuredParser#parse}、{@code EduPrintIntentExtractor#extract} / {@code assemblePrintName}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：无返回值，写入 {@link #printName}。</li>
     * </ul>
     *
     * @param printName 印刷材料名称
     */
    public void setPrintName(String printName) {
        this.printName = printName;
    }

    /**
     * 获取颜色类别（带空值安全兜底，确保永不返回 {@code null}）。
     * <p>
     * 核心逻辑：若外部或反序列化将 {@link #colorCategory} 显式置为 {@code null}，统一兜底返回默认业务值 {@code "黑白"}，
     * 避免前端颜色选择器出现未选中空态或后续统计口径缺失。<br>
     * 事务/权限/校验：无（纯 DTO Getter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：Jackson 序列化器（输出 JSON 字段 {@code colorCategory}）、业务调用方及单元测试；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：输出至响应 JSON 的 {@code data.colorCategory}（最终落库 {@code edu_print_record.color_category}）。</li>
     * </ul>
     *
     * @return 非空颜色类别，通常为 {@code "黑白"} 或 {@code "彩色"}；字段为 {@code null} 时兜底返回 {@code "黑白"}
     */
    public String getColorCategory() {
        // 防止反序列化或外部 setter 传入 null 导致前端颜色下拉框失焦，校园文印默认绝大多数为黑白印刷
        return colorCategory != null ? colorCategory : "黑白";
    }

    /**
     * 设置颜色类别。
     * <p>
     * 事务/权限/校验：无（纯 DTO Setter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：业务解析器或 JSON 反序列化器；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：无返回值，写入 {@link #colorCategory}（即使传入 {@code null}，读取时仍由 {@link #getColorCategory()} 兜底为 {@code "黑白"}）。</li>
     * </ul>
     *
     * @param colorCategory 颜色类别（推荐 {@code "黑白"} / {@code "彩色"}）
     */
    public void setColorCategory(String colorCategory) {
        this.colorCategory = colorCategory;
    }

    /**
     * 获取文印用途说明。
     * <p>
     * 事务/权限/校验：无（纯 DTO Getter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：Jackson 序列化器、前端表单预填消费方；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：输出至响应 JSON 的 {@code data.printPurpose}（最终落库 {@code edu_print_record.print_purpose}）。</li>
     * </ul>
     *
     * @return 文印用途字符串，未提取到时为 {@code null}
     */
    public String getPrintPurpose() {
        return printPurpose;
    }

    /**
     * 设置文印用途说明。
     * <p>
     * 事务/权限/校验：无（纯 DTO Setter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：解析器或 JSON 反序列化器；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：无返回值，写入 {@link #printPurpose}。</li>
     * </ul>
     *
     * @param printPurpose 文印用途说明
     */
    public void setPrintPurpose(String printPurpose) {
        this.printPurpose = printPurpose;
    }

    /**
     * 获取文印用途说明的兼容别名 Getter（映射至 {@link #printPurpose}）。
     * <p>
     * 兼容说明：保留 {@code purpose} 属性名访问器，确保 Jackson 序列化 JSON 时同时输出 {@code printPurpose} 与 {@code purpose} 两个字段，
     * 向下兼容旧版前端表单或外部调用方读取 {@code purpose} 字段。<br>
     * 事务/权限/校验：无（纯 DTO 别名 Getter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：Jackson 序列化器及依赖旧字段名 {@code purpose} 的调用方；</li>
     *   <li>内部依赖：直接返回底层字段 {@link #printPurpose}；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：输出至响应 JSON 的 {@code data.purpose} 兼容属性。</li>
     * </ul>
     *
     * @return 文印用途说明，与 {@link #getPrintPurpose()} 返回值完全一致
     */
    public String getPurpose() {
        return printPurpose;
    }

    /**
     * 设置文印用途说明的兼容别名 Setter（同步写入 {@link #printPurpose}）。
     * <p>
     * 兼容说明：当反序列化请求体或旧版调用方仅传入 {@code purpose} 时，将其统一写入规范字段 {@link #printPurpose}。<br>
     * 事务/权限/校验：无（纯 DTO 别名 Setter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：Jackson 反序列化器及旧字段名调用方；</li>
     *   <li>内部依赖：写入底层字段 {@link #printPurpose}；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：无返回值，更新 {@link #printPurpose}。</li>
     * </ul>
     *
     * @param purpose 文印用途说明
     */
    public void setPurpose(String purpose) {
        this.printPurpose = purpose;
    }

    /**
     * 获取特殊装订与排版备注说明。
     * <p>
     * 事务/权限/校验：无（纯 DTO Getter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：Jackson 序列化器、单元测试；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：输出至响应 JSON 的 {@code data.remark}（最终落库 {@code edu_print_record.remark}）。</li>
     * </ul>
     *
     * @return 备注说明文本，无特殊说明时为 {@code null}
     */
    public String getRemark() {
        return remark;
    }

    /**
     * 设置特殊装订与排版备注说明。
     * <p>
     * 事务/权限/校验：无（纯 DTO Setter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code EduPrintIntentExtractor#extract}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：无返回值，写入 {@link #remark}。</li>
     * </ul>
     *
     * @param remark 备注说明文本
     */
    public void setRemark(String remark) {
        this.remark = remark;
    }

    /**
     * 获取本次解析是否成功的标志。
     * <p>
     * 事务/权限/校验：无（纯 DTO Getter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：Jackson 序列化器、单元测试 {@code ChatPrefillRegressionTest} / {@code EduPrintExtraPaperAndWechatImportTest}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：输出至响应 JSON 的 {@code data.success}，前端据此决定是否弹出预填确认抽屉或提示失败。</li>
     * </ul>
     *
     * @return 是否成功识别（默认 {@code true}；空输入、异常或未发现任何需求时为 {@code false}）
     */
    public Boolean getSuccess() {
        return success;
    }

    /**
     * 设置本次解析是否成功的标志。
     * <p>
     * 事务/权限/校验：无（纯 DTO Setter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController#textParse}、{@code EduOcrServiceImpl#parseScreenshot}、{@code ChatPrefillParser#parse}、{@code WechatExportStructuredParser#parse}、{@code EduPrintIntentExtractor#extract}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：无返回值，写入 {@link #success}。</li>
     * </ul>
     *
     * @param success 成功标志
     */
    public void setSuccess(Boolean success) {
        this.success = success;
    }

    /**
     * 获取识别结果提示或错误消息。
     * <p>
     * 事务/权限/校验：无（纯 DTO Getter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：Jackson 序列化器、单元测试；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：输出至响应 JSON 的 {@code data.msg}，供前端弹出提示条。</li>
     * </ul>
     *
     * @return 提示或错误消息文本，未设置时为 {@code null}
     */
    public String getMsg() {
        return msg;
    }

    /**
     * 设置识别结果提示或错误消息。
     * <p>
     * 事务/权限/校验：无（纯 DTO Setter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController#textParse}、{@code EduOcrServiceImpl#parseScreenshot}、{@code ChatPrefillParser#parse}、{@code WechatExportStructuredParser#parse}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：无返回值，写入 {@link #msg}。</li>
     * </ul>
     *
     * @param msg 提示或错误消息文本
     */
    public void setMsg(String msg) {
        this.msg = msg;
    }

    /**
     * 获取识别出的所有相关文档/材料文件名列表。
     * <p>
     * 事务/权限/校验：无（纯 DTO Getter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：Jackson 序列化器、单元测试；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：输出至响应 JSON 的 {@code data.documentList}，供前端汇总展示附件文件名清单。</li>
     * </ul>
     *
     * @return 原始文档文件名列表（默认非空 {@code ArrayList}，被显式设为 {@code null} 时返回 {@code null}）
     */
    public java.util.List<String> getDocumentList() {
        return documentList;
    }

    /**
     * 设置识别出的所有相关文档/材料文件名列表。
     * <p>
     * 事务/权限/校验：无（纯 DTO Setter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code ChatPrefillParser#parse}、{@code WechatExportStructuredParser#parse}、{@code EduPrintIntentExtractor#extract}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：无返回值，写入 {@link #documentList}。</li>
     * </ul>
     *
     * @param documentList 文档文件名列表
     */
    public void setDocumentList(java.util.List<String> documentList) {
        this.documentList = documentList;
    }

    /**
     * 获取申请教师是否已在档案库匹配确认的标志。
     * <p>
     * 事务/权限/校验：无（纯 DTO Getter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：Jackson 序列化器、单元测试；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：输出至响应 JSON 的 {@code data.teacherMatched}，决定前端是否高亮提示用户手动选择教师。</li>
     * </ul>
     *
     * @return 是否已匹配确认（默认 {@code false}）
     */
    public Boolean getTeacherMatched() {
        return teacherMatched;
    }

    /**
     * 设置申请教师是否已在档案库匹配确认的标志。
     * <p>
     * 事务/权限/校验：无（纯 DTO Setter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code EduPrintIntentExtractor#matchTeacher}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：无返回值，写入 {@link #teacherMatched}。</li>
     * </ul>
     *
     * @param teacherMatched 是否已匹配确认
     */
    public void setTeacherMatched(Boolean teacherMatched) {
        this.teacherMatched = teacherMatched;
    }

    /**
     * 获取识别出的多任务/多天印刷任务清单。
     * <p>
     * 事务/权限/校验：无（纯 DTO Getter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code EduOcrServiceImpl#matchTeachersForTasks} / {@code checkExistingRecordsAndArrangeQueue}、{@code WechatExportStructuredParser#parse}、Jackson 序列化器、单元测试；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：供服务层遍历执行教师匹配与历史单据查重，最终输出至响应 JSON 的 {@code data.taskList} 供前端逐条核对批量登记。</li>
     * </ul>
     *
     * @return 印刷任务项列表（默认初始化为空列表）
     */
    public java.util.List<PrintTaskItem> getTaskList() {
        return taskList;
    }

    /**
     * 设置识别出的多任务/多天印刷任务清单。
     * <p>
     * 事务/权限/校验：无（纯 DTO Setter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code ChatPrefillParser#parse}、{@code WechatExportStructuredParser#parse}、{@code EduPrintIntentExtractor#extract}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：无返回值，写入 {@link #taskList}。</li>
     * </ul>
     *
     * @param taskList 印刷任务项列表
     */
    public void setTaskList(java.util.List<PrintTaskItem> taskList) {
        this.taskList = taskList;
    }

    /**
     * 获取首个未登记且未跳过任务的队列索引。
     * <p>
     * 事务/权限/校验：无（纯 DTO Getter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：Jackson 序列化器、单元测试 {@code EduPrintExtraPaperAndWechatImportTest}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：输出至响应 JSON 的 {@code data.firstUnregisteredIndex}，前端打开批量登记工作台时自动定位并聚焦该索引对应的任务卡片。</li>
     * </ul>
     *
     * @return 0 基任务索引（默认为 {@code 0}；若前端或特定逻辑标记全部已登记时约定为 {@code -1}）
     */
    public Integer getFirstUnregisteredIndex() {
        return firstUnregisteredIndex;
    }

    /**
     * 设置首个未登记且未跳过任务的队列索引。
     * <p>
     * 事务/权限/校验：无（纯 DTO Setter）。
     * </p>
     *
     * <h4>【调用链路】</h4>
     * <ul>
     *   <li>上游调用方：{@code EduOcrServiceImpl#checkExistingRecordsAndArrangeQueue}、{@code ChatPrefillParser#parse}、{@code WechatExportStructuredParser#parse}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：无返回值，写入 {@link #firstUnregisteredIndex}。</li>
     * </ul>
     *
     * @param firstUnregisteredIndex 0 基任务索引（或全部已登记时为 {@code -1}）
     */
    public void setFirstUnregisteredIndex(Integer firstUnregisteredIndex) {
        this.firstUnregisteredIndex = firstUnregisteredIndex;
    }

    /**
     * 识别出的所有多任务/多天/多会话印刷任务清单（默认初始化为空列表，避免空指针）。
     * <p>
     * 非数据库字段；每条 {@link PrintTaskItem} 对应前端批量核对队列中的一张候选印刷登记卡片。
     * </p>
     */
    private java.util.List<PrintTaskItem> taskList = new java.util.ArrayList<>();

    /**
     * 首个未登记且未跳过任务在 {@link #taskList} 中的 0 基索引（默认 {@code 0}；按约定全部已登记时可设为 {@code -1}）。
     * <p>
     * 非数据库字段；由 {@code EduOcrServiceImpl#checkExistingRecordsAndArrangeQueue} 结合 {@code edu_print_record} 判重后计算回填，用于前端默认聚焦第一条待办任务。
     * </p>
     */
    private Integer firstUnregisteredIndex = 0;

    /**
     * 单个候选印刷任务项 DTO（用于多天记录、多会话、多文件多次印刷的拆解、证据溯源与历史排重）。
     * <p>
     * 所属模块：doupi-edu（教务文印管理模块）<br>
     * 所属分层：Entity/Domain/DTO/VO（嵌套数据传输对象）
     * </p>
     *
     * <h3>核心职责与业务定位</h3>
     * <ul>
     *   <li>代表一次解析产出的单条待核对印刷任务，与最终提交的 {@code EduPrintRecord}（表 {@code edu_print_record}）字段一一映射；</li>
     *   <li>保存来源会话/消息溯源信息（{@link #sourceConversationId}、{@link #sourceMessageId}、{@link #sourceMessageIds}）与字段级证据映射 {@link #fieldEvidence}，
     *       确保前端可以精准定位每个预填字段出自哪一条聊天消息；</li>
     *   <li>严格隔离“微信本地导出相对路径（{@link #exportMediaUrl} / {@link #attachmentRelativePath}）”与“已上传服务端原稿 URL（{@link #attachment}）”，
     *       防止前端将本地路径误判为已上传而跳过文件上传；</li>
     *   <li>承载历史查重结果（{@link #alreadyRegistered}、{@link #existingPrintId}、{@link #existingRecordDesc}）、人工复核提示 {@link #reviewReasons}
     *       及操作状态控制（{@link #skipped}、{@link #reprintConfirmed}），避免同一微信消息重复登记扣减库存。</li>
     * </ul>
     *
     * <h3>【调用总览】</h3>
     * <ul>
     *   <li><b>上游构造方</b>：{@code ChatPrefillParser#parse} / {@code create}、{@code EduPrintIntentExtractor#buildTaskList}；</li>
     *   <li><b>加工与补全方</b>：{@code WechatExportStructuredParser#parse}（回填会话信息与发送人）、{@code EduOcrServiceImpl#matchTeachersForTasks}（查询 {@code edu_teacher} 匹配教师档案）、
     *       {@code EduOcrServiceImpl#checkExistingRecordsAndArrangeQueue}（查询 {@code edu_print_record} 执行精确/同名判重并复用历史已上传附件）；</li>
     *   <li><b>下游消费方</b>：经 {@code EduPrintRecordController} 返回前端工作台，人工确认后转换为 {@code EduPrintRecord} 提交保存至 {@code edu_print_record}。</li>
     * </ul>
     */
    public static class PrintTaskItem implements Serializable 
    {
        /** Java 序列化版本 UID */
        private static final long serialVersionUID = 1L;

        /**
         * 当前解析批次内的候选任务唯一 ID（通常由 {@code "task-" + 触发消息局部ID} 组成，如 {@code "task-m0"}）。
         * <p>
         * 非数据库字段；供前端列表渲染 {@code key}、任务切换与本地状态管理使用。
         * </p>
         */
        private String taskId;

        /**
         * 获取候选任务唯一 ID。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：Jackson 序列化器、单元测试 {@code ChatPrefillRegressionTest}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：输出至响应 JSON 的 {@code data.taskList[*].taskId}。</li>
         * </ul>
         *
         * @return 候选任务唯一 ID，未初始化时为 {@code null}
         */
        public String getTaskId() { return taskId; }

        /**
         * 设置候选任务唯一 ID。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#create}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #taskId}。</li>
         * </ul>
         *
         * @param value 候选任务唯一 ID
         */
        public void setTaskId(String value) { this.taskId = value; }

        /**
         * 触发本印刷任务的聊天发送人显示名（在非“文件传输助手”会话中，若原发送人为 {@code "我"} 则由 {@code WechatExportStructuredParser} 回退为对方会话名）。
         * <p>
         * 非数据库直接字段；用于 {@code EduOcrServiceImpl#matchTeachersForTasks} 唯一匹配 {@code edu_teacher.teacher_name}。
         * </p>
         */
        private String sender;

        /**
         * 获取触发任务的发送人显示名。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code WechatExportStructuredParser#parse}、{@code EduOcrServiceImpl#matchTeachersForTasks}、Jackson 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：用于自动匹配教师并展示在任务卡片头部。</li>
         * </ul>
         *
         * @return 发送人显示名，未提取到时为 {@code null}
         */
        public String getSender() { return sender; }

        /**
         * 设置触发任务的发送人显示名。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#create}、{@code WechatExportStructuredParser#parse}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #sender}。</li>
         * </ul>
         *
         * @param value 发送人显示名
         */
        public void setSender(String value) { this.sender = value; }

        /**
         * 构成该印刷任务的所有关联源消息局部 ID 列表（元素对应 {@link SourceMessage#id}，按出现顺序去重保存）。
         * <p>
         * 非数据库字段；用于前端点击任务卡片时高亮对应的多条聊天消息，并由 {@code ChatPrefillParser} 聚合推导 {@link #sourceMessageId}。
         * </p>
         */
        private java.util.List<String> sourceMessageIds;

        /**
         * 获取关联源消息局部 ID 列表。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse} / {@code evidence}、Jackson 序列化器、单元测试；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：输出至 JSON 的 {@code sourceMessageIds} 供前端定位原文消息。</li>
         * </ul>
         *
         * @return 源消息局部 ID 列表，未初始化时可能为 {@code null}
         */
        public java.util.List<String> getSourceMessageIds() { return sourceMessageIds; }

        /**
         * 设置关联源消息局部 ID 列表。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#create}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #sourceMessageIds}。</li>
         * </ul>
         *
         * @param value 源消息局部 ID 列表
         */
        public void setSourceMessageIds(java.util.List<String> value) { this.sourceMessageIds = value; }

        /**
         * 字段级证据溯源映射（Key 为字段名，如 {@code "printName"}、{@code "printCount"}、{@code "printSide"}、{@code "pageCount"}、{@code "paperType"}、{@code "remark"}、{@code "instruction"}；
         * Value 为提取出该字段值的 {@link SourceMessage#id} 列表）。
         * <p>
         * 非数据库字段；供前端实现“点击某个预填项定位到对应聊天语句”的可解释性核对交互。
         * </p>
         */
        private java.util.Map<String, java.util.List<String>> fieldEvidence;

        /**
         * 获取字段级证据溯源映射。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#evidence}、Jackson 序列化器、单元测试 {@code ChatPrefillRegressionTest}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：输出至 JSON 的 {@code fieldEvidence} 供前端字段级证据高亮。</li>
         * </ul>
         *
         * @return 字段名到源消息 ID 列表的映射，未初始化时可能为 {@code null}
         */
        public java.util.Map<String, java.util.List<String>> getFieldEvidence() { return fieldEvidence; }

        /**
         * 设置字段级证据溯源映射。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#create}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #fieldEvidence}。</li>
         * </ul>
         *
         * @param value 字段名到源消息 ID 列表的映射
         */
        public void setFieldEvidence(java.util.Map<String, java.util.List<String>> value) { this.fieldEvidence = value; }

        /**
         * 需要人工复核的原因提示列表（例如：{@code "份数未知"}、{@code "页数未知"}、{@code "单双面未知"}、{@code "附件缺失"}、
         * {@code "指令关联存在歧义，请确认对应材料"}、{@code "该聊天消息已登记，如需再次提交请选择重印"}、{@code "疑似已有同名登记，请确认不是重复登记"} 等）。
         * <p>
         * 非数据库字段；列表非空时前端对任务卡片展示醒目复核标签，引导文印员重点核对。
         * </p>
         */
        private java.util.List<String> reviewReasons;

        /**
         * 获取人工复核原因提示列表。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}、{@code EduOcrServiceImpl#checkExistingRecordsAndArrangeQueue}、Jackson 序列化器、单元测试；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：输出至 JSON 的 {@code reviewReasons} 驱动前端告警与核对清单展示。</li>
         * </ul>
         *
         * @return 人工复核原因列表，未初始化时可能为 {@code null}
         */
        public java.util.List<String> getReviewReasons() { return reviewReasons; }

        /**
         * 设置人工复核原因提示列表。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#create}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #reviewReasons}。</li>
         * </ul>
         *
         * @param value 人工复核原因列表
         */
        public void setReviewReasons(java.util.List<String> value) { this.reviewReasons = value; }

        /**
         * 任务原稿附件当前状态枚举值。
         * <p>
         * 枚举取值说明：
         * <ul>
         *   <li>{@code "ready"}：微信本地导出目录中存在有效媒体文件（{@link #exportMediaUrl} 非空且未缺失），待前端读取上传至学校服务器；</li>
         *   <li>{@code "available"}：已复用历史同名有效登记记录的服务端原稿附件链接（{@link #attachment} 已填充，无需重复上传）；</li>
         *   <li>{@code "missing"}：缺少原稿文件或本地导出失败/未下载（默认值，需人工补传）。</li>
         * </ul>
         * </p>
         */
        private String attachmentStatus;

        /**
         * 获取任务原稿附件状态枚举值。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：Jackson 序列化器、单元测试 {@code EduPrintExtraPaperAndWechatImportTest}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：输出至 JSON 的 {@code attachmentStatus}，前端据此决定自动上传本地导出文件、直接复用已有附件或提示缺失。</li>
         * </ul>
         *
         * @return 附件状态（{@code "ready"} / {@code "available"} / {@code "missing"}）
         */
        public String getAttachmentStatus() { return attachmentStatus; }

        /**
         * 设置任务原稿附件状态枚举值。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#create} / {@code parse}、{@code EduOcrServiceImpl#checkExistingRecordsAndArrangeQueue}（复用历史附件时设为 {@code "available"}）；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #attachmentStatus}。</li>
         * </ul>
         *
         * @param value 附件状态（{@code "ready"} / {@code "available"} / {@code "missing"}）
         */
        public void setAttachmentStatus(String value) { this.attachmentStatus = value; }

        /**
         * 来源微信导出会话唯一 ID。
         * <p>
         * 对应数据库字段：{@code edu_print_record.source_conversation_id}；在 {@code EduOcrServiceImpl#checkExistingRecordsAndArrangeQueue} 中用于按会话批量查询历史登记并精确判重。
         * </p>
         */
        private String sourceConversationId;

        /**
         * 获取来源微信导出会话唯一 ID。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}、{@code WechatExportStructuredParser#parse}、{@code EduOcrServiceImpl#checkExistingRecordsAndArrangeQueue}（查询 {@code edu_print_record}）、Jackson 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：间接作为 {@code EduPrintRecordMapper#selectEduPrintRecordList} 查询条件；</li>
         *   <li>返回流向：提交登记时透传为 {@code EduPrintRecord.sourceConversationId} 落库。</li>
         * </ul>
         *
         * @return 来源会话 ID，非结构化导入场景为 {@code null}
         */
        public String getSourceConversationId() { return sourceConversationId; }

        /**
         * 设置来源微信导出会话唯一 ID。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#create} / {@code parse}、{@code WechatExportStructuredParser#parse}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #sourceConversationId}。</li>
         * </ul>
         *
         * @param value 来源会话 ID
         */
        public void setSourceConversationId(String value) { this.sourceConversationId = value; }

        /**
         * 来源微信导出会话显示名称（如联系人备注名或群聊名）。
         * <p>
         * 非数据库字段；作为 {@code EduOcrServiceImpl#matchTeachersForTasks} 匹配申请教师的备用候选名，并在前端展示来源会话标签。
         * </p>
         */
        private String sourceConversationName;

        /**
         * 获取来源微信导出会话显示名称。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}、{@code WechatExportStructuredParser#parse}、{@code EduOcrServiceImpl#matchTeachersForTasks}、Jackson 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：用于教师自动匹配与前端卡片来源展示。</li>
         * </ul>
         *
         * @return 来源会话显示名称
         */
        public String getSourceConversationName() { return sourceConversationName; }

        /**
         * 设置来源微信导出会话显示名称。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#create} / {@code parse}、{@code WechatExportStructuredParser#parse}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #sourceConversationName}。</li>
         * </ul>
         *
         * @param value 来源会话显示名称
         */
        public void setSourceConversationName(String value) { this.sourceConversationName = value; }

        /**
         * 来源微信主消息稳定标识（优先取文件消息的 {@link SourceMessage#rawMessageId}，无文件消息时以逗号拼接关联消息标识）。
         * <p>
         * 对应数据库字段：{@code edu_print_record.source_message_id}；与 {@link #sourceConversationId} 联合作为精确防重复登记的业务键（见 {@code EduOcrServiceImpl#sourceMessageMatches}）。
         * </p>
         */
        private String sourceMessageId;

        /**
         * 获取来源微信主消息稳定标识。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}、{@code EduOcrServiceImpl#checkExistingRecordsAndArrangeQueue}、Jackson 序列化器、单元测试；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：在服务层与 {@code edu_print_record.source_message_id} 做交集比对；</li>
         *   <li>返回流向：提交登记时透传为 {@code EduPrintRecord.sourceMessageId} 落库。</li>
         * </ul>
         *
         * @return 来源主消息稳定标识
         */
        public String getSourceMessageId() { return sourceMessageId; }

        /**
         * 设置来源微信主消息稳定标识。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #sourceMessageId}。</li>
         * </ul>
         *
         * @param value 来源主消息稳定标识
         */
        public void setSourceMessageId(String value) { this.sourceMessageId = value; }

        /**
         * 微信本地导出目录内该任务对应原稿文件的媒体相对路径（来源于 {@link SourceMessage#exportMediaUrl}）。
         * <p>
         * 非数据库字段；仅用于前端在用户本地微信导出文件夹中定位文件并触发上传，严禁直接当作服务端附件地址提交入库。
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
         *   <li>上游调用方：Jackson 序列化器、单元测试 {@code EduPrintExtraPaperAndWechatImportTest}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：输出至 JSON 的 {@code exportMediaUrl}，供前端匹配本地导出目录中的待上传文件。</li>
         * </ul>
         *
         * @return 微信导出媒体相对路径，非微信导出或无文件时为 {@code null}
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
         *   <li>上游调用方：{@code ChatPrefillParser#parse}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #exportMediaUrl}。</li>
         * </ul>
         *
         * @param value 微信导出媒体相对路径
         */
        public void setExportMediaUrl(String value) { this.exportMediaUrl = value; }

        /**
         * 已上传到学校服务器的原稿附件访问地址（对应数据库字段：{@code edu_print_record.attachment}）。
         * <p>
         * 严禁与微信本地导出相对路径 {@link #exportMediaUrl} 共用字段，防止前端误判已上传而跳过上传；
         * 仅在历史同名有效记录命中秒传复用（{@code EduOcrServiceImpl#checkExistingRecordsAndArrangeQueue}）或前端完成真实上传后才应有值。
         * </p>
         */
        private String attachment;

        /**
         * 获取已上传到学校的原稿附件地址。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code EduOcrServiceImpl#checkExistingRecordsAndArrangeQueue}（判断是否可复用历史附件）、Jackson 序列化器、单元测试；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：输出至 JSON 的 {@code attachment}，提交登记时直接写入 {@code edu_print_record.attachment}。</li>
         * </ul>
         *
         * @return 服务端原稿附件地址；尚未上传且未复用历史记录时为 {@code null}
         */
        public String getAttachment() { return attachment; }

        /**
         * 设置已上传到学校的原稿附件地址。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code EduOcrServiceImpl#checkExistingRecordsAndArrangeQueue}（同文件复用历史原稿链接）；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #attachment}。</li>
         * </ul>
         *
         * @param value 服务端原稿附件地址
         */
        public void setAttachment(String value) { this.attachment = value; }

        /**
         * 相对于微信导出根目录的附件完整相对路径（由会话目录名与 {@link #exportMediaUrl} 拼接规范化得到）。
         * <p>
         * 非数据库字段；供前端在整目录导入模式下直接通过 File System API 读取本地文件流。
         * </p>
         */
        private String attachmentRelativePath;

        /**
         * 获取相对于微信导出根目录的附件完整相对路径。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：Jackson 序列化器、单元测试 {@code EduPrintExtraPaperAndWechatImportTest}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：输出至 JSON 的 {@code attachmentRelativePath} 供前端定位并上传原稿。</li>
         * </ul>
         *
         * @return 附件相对路径，无附件时为 {@code null}
         */
        public String getAttachmentRelativePath() { return attachmentRelativePath; }

        /**
         * 设置相对于微信导出根目录的附件完整相对路径。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #attachmentRelativePath}。</li>
         * </ul>
         *
         * @param value 附件相对路径
         */
        public void setAttachmentRelativePath(String value) { this.attachmentRelativePath = value; }

        /**
         * 微信导出工具在导出该文件消息时产生的错误信息（如本地缓存缺失、已清理等）。
         * <p>
         * 非数据库字段；透传给前端提示文印员该附件未能自动带出，需要手工上传。
         * </p>
         */
        private String exportMediaError;

        /**
         * 获取微信媒体导出错误信息。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：Jackson 序列化器、单元测试；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：输出至 JSON 的 {@code exportMediaError} 展示在前端附件状态栏。</li>
         * </ul>
         *
         * @return 导出错误信息，无错误时为 {@code null}
         */
        public String getExportMediaError() { return exportMediaError; }

        /**
         * 设置微信媒体导出错误信息。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #exportMediaError}。</li>
         * </ul>
         *
         * @param value 导出错误信息
         */
        public void setExportMediaError(String value) { this.exportMediaError = value; }

        /**
         * 该候选任务是否已被标记跳过（默认 {@code false}；为 {@code true} 时在计算 {@link EduPrintOcrResult#firstUnregisteredIndex} 时忽略且不参与批量提交）。
         * <p>
         * 非数据库字段；对应前端工作台的“跳过本次登记”操作状态。
         * </p>
         */
        private Boolean skipped = false;

        /**
         * 获取任务是否已标记跳过。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code EduOcrServiceImpl#checkExistingRecordsAndArrangeQueue}（筛选首个未登记且未跳过索引）、Jackson 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：控制待办焦点计算与前端勾选跳过状态。</li>
         * </ul>
         *
         * @return 是否已跳过（默认 {@code false}）
         */
        public Boolean getSkipped() { return skipped; }

        /**
         * 设置任务是否已标记跳过。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：前端状态回传或单元测试；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #skipped}。</li>
         * </ul>
         *
         * @param value 是否跳过标志
         */
        public void setSkipped(Boolean value) { this.skipped = value; }

        /**
         * 当 {@link #alreadyRegistered} 为 {@code true} 时，用户是否已明确确认执行“重印”（默认 {@code false}）。
         * <p>
         * 非持久化控制字段（对应提交实体 {@code EduPrintRecord.reprintConfirmed}）；仅当文印员显式点击“选择重印”置为 {@code true} 后，后端新增登记才允许放行相同来源消息的二次入库。
         * </p>
         */
        private Boolean reprintConfirmed = false;

        /**
         * 获取是否已明确确认重印标志。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：Jackson 序列化器、单元测试 {@code EduPrintExtraPaperAndWechatImportTest}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：输出至 JSON 的 {@code reprintConfirmed}，防止已登记任务在未确认情况下被误提交。</li>
         * </ul>
         *
         * @return 是否已确认重印（默认 {@code false}）
         */
        public Boolean getReprintConfirmed() { return reprintConfirmed; }

        /**
         * 设置是否已明确确认重印标志。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code EduOcrServiceImpl#checkExistingRecordsAndArrangeQueue}（命中已登记时显式重置为 {@code false}）；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #reprintConfirmed}。</li>
         * </ul>
         *
         * @param value 是否确认重印标志
         */
        public void setReprintConfirmed(Boolean value) { this.reprintConfirmed = value; }

        /**
         * 纯净印刷材料名称（已去除文件扩展名与 HTML 空格转义 {@code &#x20;}，或在旧版抽取器中已剔除科目、年级前缀）。
         * <p>
         * 对应数据库字段：{@code edu_print_record.print_name}；同时作为同会话/跨会话疑似重复登记的检索关键字。
         * </p>
         */
        private String printName;

        /**
         * 原始文档文件名（含扩展名，如 {@code "作文训练（2）.doc"}）。
         * <p>
         * 非数据库独立列；用于在 {@code ChatPrefillParser} 中判断材料名是否完整（非空时移除“缺少材料名称”复核提示）以及汇聚到顶层 {@link EduPrintOcrResult#documentList}。
         * </p>
         */
        private String originalDocName;

        /**
         * 对话中的时间线/时间戳标识（如 {@code "2026-09-15 16:08:00"}、{@code "星期四 11:03"}、{@code "昨天 15:30"}）。
         * <p>
         * 非数据库直接列（供前端展示并辅助确定 {@code edu_print_record.print_time}）。
         * </p>
         */
        private String timeSnippet;

        /**
         * 匹配到的申请教师主键 ID。
         * <p>
         * 对应数据库字段：{@code edu_print_record.teacher_id}，关联 {@code edu_teacher.teacher_id}；仅在精确或包含唯一匹配时由服务层填充。
         * </p>
         */
        private Long teacherId;

        /**
         * 匹配到的申请教师姓名（冗余展示字段，关联 {@code edu_teacher.teacher_name}）。
         */
        private String teacherName;

        /**
         * 当前任务的申请教师是否已在教职工档案库中唯一匹配成功（默认 {@code false}）。
         * <p>
         * 非数据库字段；为 {@code false} 时前端引导人工选择教师或改填学生姓名。
         * </p>
         */
        private Boolean teacherMatched = false;

        /**
         * 适用年级名称（如 {@code "高一"}、{@code "初三"}；当匹配到教师且任务年级为空时可从 {@code edu_teacher.grade} 自动补全）。
         * <p>
         * 对应数据库字段：{@code edu_print_record.grade}。
         * </p>
         */
        private String grade;

        /**
         * 适用学科名称（如 {@code "语文"}、{@code "数学"}；当匹配到教师且任务学科为空时可从 {@code edu_teacher.subject} 自动补全）。
         * <p>
         * 非 {@code edu_print_record} 独立列，仅用于前端辅助展示与分类识别。
         * </p>
         */
        private String subject;

        /**
         * 匹配或提取的班级主键 ID（对应数据库字段：{@code edu_print_record.class_id}，关联 {@code edu_class.class_id}）。
         */
        private Long classId;

        /**
         * 匹配或提取的班级名称（对应数据库字段：{@code edu_print_record.class_name}，关联 {@code edu_class.class_name}）。
         */
        private String className;

        /**
         * 提取的印刷份数（对应数据库字段：{@code edu_print_record.print_count}；未识别时为 {@code null} 并触发 {@code "份数未知"} 复核原因）。
         */
        private Long printCount;

        /**
         * 提取的每份页数（对应数据库字段：{@code edu_print_record.page_count}；未识别时为 {@code null}，命中历史同名复用附件时可带出历史页数，否则触发 {@code "页数未知"} 复核原因）。
         */
        private Long pageCount;

        /**
         * 提取的印刷方式字典值（对应数据库字段：{@code edu_print_record.print_side}）。
         * <p>
         * 字典枚举值：{@code "1"} = 单页印刷（单面），{@code "2"} = 双页印刷（双面/正反面）；未识别时为 {@code null} 并触发 {@code "单双面未知"} 复核原因。
         * </p>
         */
        private String printSide;

        /**
         * 颜色类别（对应数据库字段：{@code edu_print_record.color_category}；默认 {@code "黑白"}，可选 {@code "黑白"} / {@code "彩色"}）。
         */
        private String colorCategory = "黑白";

        /**
         * 文印用途说明（对应数据库字段：{@code edu_print_record.print_purpose}；同时提供 {@link #getPurpose()} / {@link #setPurpose(String)} 别名访问）。
         */
        private String printPurpose;

        /**
         * 提取的纸张规格类型（对应数据库字段：{@code edu_print_record.paper_type}；常见枚举值 {@code "A3"} / {@code "A4"} / {@code "8K"} / {@code "16K"}，复用历史同名附件时可自动带出）。
         */
        private String paperType;

        /**
         * 匹配到的纸张耗材物品主键 ID（对应数据库字段：{@code edu_print_record.paper_goods_id}，关联 {@code edu_goods.goods_id}）。
         */
        private Long paperGoodsId;

        /**
         * 匹配到的纸张耗材物品名称（冗余展示字段，关联 {@code edu_goods.goods_name}）。
         */
        private String paperGoodsName;

        /**
         * 是否已在数据库 {@code edu_print_record} 中通过相同 {@code (sourceConversationId, sourceMessageId)} 有效记录完成登记（默认 {@code false}）。
         * <p>
         * 非数据库字段；仅在精确来源匹配时置为 {@code true}（默认阻断自动重复提交，需人工点击重印），单纯同名疑似重复不会置为 {@code true}。
         * </p>
         */
        private Boolean alreadyRegistered = false;

        /**
         * 已登记或疑似重复命中的历史印刷单据主键 ID（对应数据库字段：{@code edu_print_record.print_id}）。
         * <p>
         * 用于前端展示历史单据编号并支持跳转查看原单详情。
         * </p>
         */
        private Long existingPrintId;

        /**
         * 已登记或疑似重复命中的历史单据摘要说明（如 {@code "已登记（来源会话与消息匹配）：单据 #123，2026-09-15"} 或 {@code "疑似重复（同联系人已有同名材料）：单据 #123，2026-09-15"}）。
         * <p>
         * 非数据库字段；由 {@code EduOcrServiceImpl#checkExistingRecordsAndArrangeQueue} 拼接生成，供前端直观展示重复依据。
         * </p>
         */
        private String existingRecordDesc;

        /**
         * 获取任务纯净印刷材料名称。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}（点名匹配材料名）、{@code WechatExportStructuredParser#parse}、{@code EduOcrServiceImpl#checkExistingRecordsAndArrangeQueue}（同名查重查询 {@code edu_print_record}）、Jackson 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：间接用于 {@code EduPrintRecordMapper#selectEduPrintRecordList} 按材料名检索；</li>
         *   <li>返回流向：预填前端印刷名称输入框（最终落库 {@code edu_print_record.print_name}）。</li>
         * </ul>
         *
         * @return 印刷材料名称，未识别时为 {@code null}
         */
        public String getPrintName() {
            return printName;
        }

        /**
         * 设置任务纯净印刷材料名称。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}、{@code EduPrintIntentExtractor#buildTaskList}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #printName}。</li>
         * </ul>
         *
         * @param printName 印刷材料名称
         */
        public void setPrintName(String printName) {
            this.printName = printName;
        }

        /**
         * 获取任务关联的原始文档文件名（含扩展名）。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}、{@code WechatExportStructuredParser#parse}（汇聚至 {@link EduPrintOcrResult#documentList}）、Jackson 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：输出至 JSON 的 {@code originalDocName} 供前端展示原文件名。</li>
         * </ul>
         *
         * @return 原始文档文件名，无对应文件消息时为 {@code null}
         */
        public String getOriginalDocName() {
            return originalDocName;
        }

        /**
         * 设置任务关联的原始文档文件名（含扩展名）。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}、{@code EduPrintIntentExtractor#buildTaskList}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #originalDocName}。</li>
         * </ul>
         *
         * @param originalDocName 原始文档文件名
         */
        public void setOriginalDocName(String originalDocName) {
            this.originalDocName = originalDocName;
        }

        /**
         * 获取任务在对话中的时间线/时间戳标识。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}、{@code WechatExportStructuredParser#parse}、{@code EduPrintIntentExtractor#extract}、Jackson 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：同步至顶层 {@link EduPrintOcrResult#timeSnippet} 及任务卡片时间展示。</li>
         * </ul>
         *
         * @return 时间戳字符串，无时间信息时为 {@code null}
         */
        public String getTimeSnippet() {
            return timeSnippet;
        }

        /**
         * 设置任务在对话中的时间线/时间戳标识。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#create}、{@code EduPrintIntentExtractor#buildTaskList}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #timeSnippet}。</li>
         * </ul>
         *
         * @param timeSnippet 时间戳标识字符串
         */
        public void setTimeSnippet(String timeSnippet) {
            this.timeSnippet = timeSnippet;
        }

        /**
         * 获取匹配到的申请教师主键 ID。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code EduOcrServiceImpl#matchTeachersForTasks}（跳过已有教师 ID 的任务）、{@code EduOcrServiceImpl#checkExistingRecordsAndArrangeQueue}（作为跨会话查重过滤条件）、Jackson 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：间接用于 {@code EduPrintRecordMapper#selectEduPrintRecordList} 查询条件；</li>
         *   <li>返回流向：提交登记时写入 {@code edu_print_record.teacher_id}。</li>
         * </ul>
         *
         * @return 申请教师主键 ID，未唯一匹配时为 {@code null}
         */
        public Long getTeacherId() {
            return teacherId;
        }

        /**
         * 设置匹配到的申请教师主键 ID。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code EduOcrServiceImpl#matchTeachersForTasks}（从 {@code edu_teacher} 匹配后回填）、{@code EduPrintIntentExtractor#buildTaskList}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #teacherId}。</li>
         * </ul>
         *
         * @param teacherId 申请教师主键 ID
         */
        public void setTeacherId(Long teacherId) {
            this.teacherId = teacherId;
        }

        /**
         * 获取匹配到的申请教师姓名。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：Jackson 序列化器、单元测试 {@code EduPrintExtraPaperAndWechatImportTest}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：输出至 JSON 的 {@code teacherName} 供前端教师选择器回显。</li>
         * </ul>
         *
         * @return 申请教师姓名，未匹配时为 {@code null}
         */
        public String getTeacherName() {
            return teacherName;
        }

        /**
         * 设置匹配到的申请教师姓名。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code EduOcrServiceImpl#matchTeachersForTasks}、{@code EduPrintIntentExtractor#buildTaskList}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #teacherName}。</li>
         * </ul>
         *
         * @param teacherName 申请教师姓名
         */
        public void setTeacherName(String teacherName) {
            this.teacherName = teacherName;
        }

        /**
         * 获取任务申请教师是否匹配成功标志。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：Jackson 序列化器、单元测试；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：输出至 JSON 的 {@code teacherMatched}，控制前端“需人工确认教师”提醒展示。</li>
         * </ul>
         *
         * @return 是否已匹配成功（默认 {@code false}）
         */
        public Boolean getTeacherMatched() {
            return teacherMatched;
        }

        /**
         * 设置任务申请教师是否匹配成功标志。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code EduOcrServiceImpl#matchTeachersForTasks}、{@code EduPrintIntentExtractor#buildTaskList}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #teacherMatched}。</li>
         * </ul>
         *
         * @param teacherMatched 是否已匹配成功
         */
        public void setTeacherMatched(Boolean teacherMatched) {
            this.teacherMatched = teacherMatched;
        }

        /**
         * 获取任务适用年级名称。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code EduOcrServiceImpl#matchTeachersForTasks}（判空后用教师档案年级补全）、Jackson 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：提交登记时写入 {@code edu_print_record.grade}。</li>
         * </ul>
         *
         * @return 年级名称，未识别时为 {@code null}
         */
        public String getGrade() {
            return grade;
        }

        /**
         * 设置任务适用年级名称。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code EduOcrServiceImpl#matchTeachersForTasks}、{@code EduPrintIntentExtractor#buildTaskList}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #grade}。</li>
         * </ul>
         *
         * @param grade 年级名称
         */
        public void setGrade(String grade) {
            this.grade = grade;
        }

        /**
         * 获取任务适用学科名称。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code EduOcrServiceImpl#matchTeachersForTasks}（判空后用教师档案学科补全）、Jackson 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：输出至 JSON 的 {@code subject} 供前端辅助展示。</li>
         * </ul>
         *
         * @return 学科名称，未识别时为 {@code null}
         */
        public String getSubject() {
            return subject;
        }

        /**
         * 设置任务适用学科名称。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code EduOcrServiceImpl#matchTeachersForTasks}、{@code EduPrintIntentExtractor#buildTaskList}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #subject}。</li>
         * </ul>
         *
         * @param subject 学科名称
         */
        public void setSubject(String subject) {
            this.subject = subject;
        }

        /**
         * 获取任务匹配的班级主键 ID。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：Jackson 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：提交登记时写入 {@code edu_print_record.class_id}。</li>
         * </ul>
         *
         * @return 班级主键 ID，未匹配时为 {@code null}
         */
        public Long getClassId() {
            return classId;
        }

        /**
         * 设置任务匹配的班级主键 ID。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code EduPrintIntentExtractor#buildTaskList}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #classId}。</li>
         * </ul>
         *
         * @param classId 班级主键 ID
         */
        public void setClassId(Long classId) {
            this.classId = classId;
        }

        /**
         * 获取任务匹配的班级名称。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：Jackson 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：提交登记时写入 {@code edu_print_record.class_name}。</li>
         * </ul>
         *
         * @return 班级名称，未识别时为 {@code null}
         */
        public String getClassName() {
            return className;
        }

        /**
         * 设置任务匹配的班级名称。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code EduPrintIntentExtractor#buildTaskList}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #className}。</li>
         * </ul>
         *
         * @param className 班级名称
         */
        public void setClassName(String className) {
            this.className = className;
        }

        /**
         * 获取任务提取的印刷份数。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}、{@code WechatExportStructuredParser#parse}、{@code EduPrintIntentExtractor#extract}、Jackson 序列化器、单元测试；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：同步至顶层首条摘要并预填表单份数（最终落库 {@code edu_print_record.print_count}）。</li>
         * </ul>
         *
         * @return 印刷份数，未提取到时为 {@code null}
         */
        public Long getPrintCount() {
            return printCount;
        }

        /**
         * 设置任务提取的印刷份数。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}、{@code EduPrintIntentExtractor#buildTaskList}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #printCount}。</li>
         * </ul>
         *
         * @param printCount 印刷份数
         */
        public void setPrintCount(Long printCount) {
            this.printCount = printCount;
        }

        /**
         * 获取任务提取的每份页数。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}、{@code WechatExportStructuredParser#parse}、{@code EduOcrServiceImpl#checkExistingRecordsAndArrangeQueue}（复用历史附件时判空回填）、Jackson 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：预填表单每份页数（最终落库 {@code edu_print_record.page_count}）。</li>
         * </ul>
         *
         * @return 每份页数，未识别时为 {@code null}
         */
        public Long getPageCount() {
            return pageCount;
        }

        /**
         * 设置任务提取的每份页数。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}、{@code EduOcrServiceImpl#checkExistingRecordsAndArrangeQueue}、{@code EduPrintIntentExtractor#buildTaskList}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #pageCount}。</li>
         * </ul>
         *
         * @param pageCount 每份页数
         */
        public void setPageCount(Long pageCount) {
            this.pageCount = pageCount;
        }

        /**
         * 获取任务提取的印刷方式字典值。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}、{@code WechatExportStructuredParser#parse}、{@code EduPrintIntentExtractor#extract}、Jackson 序列化器、单元测试；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：预填表单单双面选择（最终落库 {@code edu_print_record.print_side}）。</li>
         * </ul>
         *
         * @return 印刷方式（{@code "1"} 单页印刷，{@code "2"} 双页印刷，未知时为 {@code null}）
         */
        public String getPrintSide() {
            return printSide;
        }

        /**
         * 设置任务提取的印刷方式字典值。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}、{@code EduPrintIntentExtractor#buildTaskList}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #printSide}。</li>
         * </ul>
         *
         * @param printSide 印刷方式（{@code "1"} / {@code "2"}，允许 {@code null}）
         */
        public void setPrintSide(String printSide) {
            this.printSide = printSide;
        }

        /**
         * 获取任务提取的纸张规格类型。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}、{@code WechatExportStructuredParser#parse}、{@code EduOcrServiceImpl#checkExistingRecordsAndArrangeQueue}（复用历史记录时判空补全）、Jackson 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：预填表单纸张规格（最终落库 {@code edu_print_record.paper_type}）。</li>
         * </ul>
         *
         * @return 纸张规格类型（如 {@code "A4"}、{@code "A3"}、{@code "8K"}、{@code "16K"}），未知时为 {@code null}
         */
        public String getPaperType() {
            return paperType;
        }

        /**
         * 设置任务提取的纸张规格类型。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}、{@code EduOcrServiceImpl#checkExistingRecordsAndArrangeQueue}、{@code EduPrintIntentExtractor#buildTaskList}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #paperType}。</li>
         * </ul>
         *
         * @param paperType 纸张规格类型
         */
        public void setPaperType(String paperType) {
            this.paperType = paperType;
        }

        /**
         * 获取任务匹配的纸张耗材物品主键 ID。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：Jackson 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：提交登记时写入 {@code edu_print_record.paper_goods_id}（关联 {@code edu_goods.goods_id}）。</li>
         * </ul>
         *
         * @return 纸张耗材物品 ID，未匹配时为 {@code null}
         */
        public Long getPaperGoodsId() {
            return paperGoodsId;
        }

        /**
         * 设置任务匹配的纸张耗材物品主键 ID。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code EduPrintIntentExtractor#buildTaskList}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #paperGoodsId}。</li>
         * </ul>
         *
         * @param paperGoodsId 纸张耗材物品 ID
         */
        public void setPaperGoodsId(Long paperGoodsId) {
            this.paperGoodsId = paperGoodsId;
        }

        /**
         * 获取任务匹配的纸张耗材物品名称。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：Jackson 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：输出至 JSON 的 {@code paperGoodsName} 供前端下拉框回显。</li>
         * </ul>
         *
         * @return 纸张耗材物品名称，未匹配时为 {@code null}
         */
        public String getPaperGoodsName() {
            return paperGoodsName;
        }

        /**
         * 设置任务匹配的纸张耗材物品名称。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code EduPrintIntentExtractor#buildTaskList}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #paperGoodsName}。</li>
         * </ul>
         *
         * @param paperGoodsName 纸张耗材物品名称
         */
        public void setPaperGoodsName(String paperGoodsName) {
            this.paperGoodsName = paperGoodsName;
        }

        /**
         * 获取任务是否已在数据库中通过来源会话与消息精确登记过。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code EduOcrServiceImpl#checkExistingRecordsAndArrangeQueue}（计算 {@link EduPrintOcrResult#firstUnregisteredIndex}）、Jackson 序列化器、单元测试；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：输出至 JSON 的 {@code alreadyRegistered}，为 {@code true} 时前端默认锁定提交并提示“已登记，如需再次提交请选择重印”。</li>
         * </ul>
         *
         * @return 是否已精确登记（默认 {@code false}）
         */
        public Boolean getAlreadyRegistered() {
            return alreadyRegistered;
        }

        /**
         * 设置任务是否已在数据库中精确登记过。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code EduOcrServiceImpl#checkExistingRecordsAndArrangeQueue}（当查询 {@code edu_print_record} 命中有效同源记录时置为 {@code true}）；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #alreadyRegistered}。</li>
         * </ul>
         *
         * @param alreadyRegistered 是否已精确登记
         */
        public void setAlreadyRegistered(Boolean alreadyRegistered) {
            this.alreadyRegistered = alreadyRegistered;
        }

        /**
         * 获取命中的历史已登记或疑似重复单据主键 ID。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：Jackson 序列化器、单元测试 {@code EduPrintExtraPaperAndWechatImportTest}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：输出至 JSON 的 {@code existingPrintId}，前端可用于查看原单（关联 {@code edu_print_record.print_id}）。</li>
         * </ul>
         *
         * @return 历史单据主键 ID，未命中历史记录时为 {@code null}
         */
        public Long getExistingPrintId() {
            return existingPrintId;
        }

        /**
         * 设置命中的历史已登记或疑似重复单据主键 ID。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code EduOcrServiceImpl#checkExistingRecordsAndArrangeQueue}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #existingPrintId}。</li>
         * </ul>
         *
         * @param existingPrintId 历史单据主键 ID
         */
        public void setExistingPrintId(Long existingPrintId) {
            this.existingPrintId = existingPrintId;
        }

        /**
         * 特殊装订、排版、页码范围、替换或取消提醒等备注说明。
         * <p>
         * 对应数据库字段：{@code edu_print_record.remark}；同一任务关联多条特殊要求消息时由 {@code ChatPrefillParser} 以中文分号 {@code "；"} 追加拼接。
         * </p>
         */
        private String remark;

        /**
         * 获取特殊装订与排版备注说明。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}（多条备注拼接）、{@code EduPrintIntentExtractor#extract}、Jackson 序列化器、单元测试；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：提交登记时写入 {@code edu_print_record.remark}。</li>
         * </ul>
         *
         * @return 备注说明文本，无特殊说明时为 {@code null}
         */
        public String getRemark() {
            return remark;
        }

        /**
         * 设置特殊装订与排版备注说明。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code ChatPrefillParser#parse}、{@code EduPrintIntentExtractor#buildTaskList}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #remark}。</li>
         * </ul>
         *
         * @param remark 备注说明文本
         */
        public void setRemark(String remark) {
            this.remark = remark;
        }

        /**
         * 获取已登记或疑似重复历史单据的状态/时间描述。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：Jackson 序列化器、单元测试 {@code EduPrintExtraPaperAndWechatImportTest}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：输出至 JSON 的 {@code existingRecordDesc}，供前端以提示文案展示重复来源与日期。</li>
         * </ul>
         *
         * @return 历史单据描述文案，未命中历史记录时为 {@code null}
         */
        public String getExistingRecordDesc() {
            return existingRecordDesc;
        }

        /**
         * 设置已登记或疑似重复历史单据的状态/时间描述。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：{@code EduOcrServiceImpl#checkExistingRecordsAndArrangeQueue}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #existingRecordDesc}。</li>
         * </ul>
         *
         * @param existingRecordDesc 历史单据描述文案
         */
        public void setExistingRecordDesc(String existingRecordDesc) {
            this.existingRecordDesc = existingRecordDesc;
        }

        /**
         * 获取任务的颜色类别（带空值兜底，确保永不返回 {@code null}）。
         * <p>
         * 核心逻辑：若 {@link #colorCategory} 为 {@code null}，统一兜底返回默认颜色 {@code "黑白"}，
         * 与顶层 {@link EduPrintOcrResult#getColorCategory()} 保持一致的空安全口径。<br>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：Jackson 序列化器、前端任务表单渲染逻辑；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：输出至 JSON 的 {@code colorCategory}，提交登记时落库 {@code edu_print_record.color_category}。</li>
         * </ul>
         *
         * @return 非空颜色类别（{@code "黑白"} 或 {@code "彩色"}；字段为 {@code null} 时返回 {@code "黑白"}）
         */
        public String getColorCategory() {
            // 与顶层颜色口径保持一致：字段被置空时仍默认按校园高频黑白文印兜底
            return colorCategory != null ? colorCategory : "黑白";
        }

        /**
         * 设置任务的颜色类别。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：解析器或 JSON 反序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #colorCategory}。</li>
         * </ul>
         *
         * @param colorCategory 颜色类别（推荐 {@code "黑白"} / {@code "彩色"}）
         */
        public void setColorCategory(String colorCategory) {
            this.colorCategory = colorCategory;
        }

        /**
         * 获取任务的文印用途说明。
         * <p>
         * 事务/权限/校验：无（纯 DTO Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：Jackson 序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：输出至 JSON 的 {@code printPurpose}，提交登记时落库 {@code edu_print_record.print_purpose}。</li>
         * </ul>
         *
         * @return 文印用途说明，未提取时为 {@code null}
         */
        public String getPrintPurpose() {
            return printPurpose;
        }

        /**
         * 设置任务的文印用途说明。
         * <p>
         * 事务/权限/校验：无（纯 DTO Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：解析器或 JSON 反序列化器；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，写入 {@link #printPurpose}。</li>
         * </ul>
         *
         * @param printPurpose 文印用途说明
         */
        public void setPrintPurpose(String printPurpose) {
            this.printPurpose = printPurpose;
        }

        /**
         * 获取任务文印用途的兼容别名 Getter（映射至 {@link #printPurpose}）。
         * <p>
         * 兼容说明：用于保证 JSON 序列化同时输出 {@code purpose} 字段，兼容旧版任务卡片字段读取逻辑。<br>
         * 事务/权限/校验：无（纯 DTO 别名 Getter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：Jackson 序列化器及读取 {@code purpose} 的兼容调用方；</li>
         *   <li>内部依赖：直接返回底层字段 {@link #printPurpose}；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：输出至 JSON 的 {@code purpose} 兼容字段。</li>
         * </ul>
         *
         * @return 文印用途说明，与 {@link #getPrintPurpose()} 一致
         */
        public String getPurpose() {
            return printPurpose;
        }

        /**
         * 设置任务文印用途的兼容别名 Setter（同步写入 {@link #printPurpose}）。
         * <p>
         * 兼容说明：允许反序列化或旧调用方通过 {@code purpose} 属性名向 {@link #printPurpose} 写入用途值。<br>
         * 事务/权限/校验：无（纯 DTO 别名 Setter）。
         * </p>
         *
         * <h4>【调用链路】</h4>
         * <ul>
         *   <li>上游调用方：Jackson 反序列化器及旧字段名调用方；</li>
         *   <li>内部依赖：写入底层字段 {@link #printPurpose}；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，更新 {@link #printPurpose}。</li>
         * </ul>
         *
         * @param purpose 文印用途说明
         */
        public void setPurpose(String purpose) {
            this.printPurpose = purpose;
        }
    }
}
