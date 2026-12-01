package com.doupi.edu.service.impl.ocr;

import com.doupi.edu.domain.dto.EduPrintOcrResult.SourceMessage;
import java.util.*;
import java.util.regex.Pattern;

/**
 * 聊天文本消息归一化器（仅负责文本切分与元数据剥离，保留消息正文原貌）
 * <p>
 * 所属模块：doupi-edu（教务管理 - 文印登记与智能预填子模块）<br>
 * 所属分层：ServiceImpl（文本归一化与结构化预处理组件，位于 {@code com.doupi.edu.service.impl.ocr}）
 * </p>
 *
 * <h3>核心职责与整体功能定位</h3>
 * 将直接粘贴的微信聊天文本或 OCR 拓扑清洗后的纯聊天文本，按“发送人 + 时间戳”信封结构或逐行规则拆解为有序的
 * {@link SourceMessage} 列表，区分文件消息（{@code "file"}）与文本指令消息（{@code "text"}），同时过滤微信复制文件卡片附带的重复文件名与体积行。
 *
 * <h3>依赖的核心组件 / 工具 / 第三方库</h3>
 * <ul>
 *   <li>数据模型：{@link SourceMessage}（{@code com.doupi.edu.domain.dto.EduPrintOcrResult.SourceMessage}）；</li>
 *   <li>同包辅助工具：{@link TurnIntentResolver#isConversationalNoise(String)}（用于识别纯问询或礼貌应答，避免误判为发送人）；</li>
 *   <li>JDK 标准库：{@link java.util.List}、{@link java.util.ArrayList}、{@link java.util.regex.Pattern}。</li>
 * </ul>
 *
 * <h3>业务定位与适用场景</h3>
 * <ul>
 *   <li>承接 PC/手机微信直接复制粘贴的多轮聊天记录（含“姓名\n时间\n消息体”格式）；</li>
 *   <li>承接微信截图 OCR 后由 {@code ChatTopologyParser} 组装出的无发送人/时间信封的纯净文本；</li>
 *   <li>为下游 {@link ChatPrefillParser} 提供统一粒度的消息流，并辅助剥离文件名展示前缀。</li>
 * </ul>
 *
 * <h3>【调用总览】</h3>
 * <ul>
 *   <li><b>上游调用方</b>：
 *     <ul>
 *       <li>{@code com.doupi.edu.service.impl.EduOcrServiceImpl#parseScreenshot}（调用 {@link #normalize(String)} 处理 OCR 清洗文本，触发自 {@code POST /edu/record/ocr-parse}）；</li>
 *       <li>{@link ChatPrefillParser#parse(String)}（调用 {@link #normalize(String)} 处理纯文本输入，触发自 {@code POST /edu/record/text-parse}）；</li>
 *       <li>{@link ChatPrefillParser#parse(String, List)}（调用 {@link #fileName(String)} 提取纯文件名，覆盖截图 OCR、纯文本及微信导出目录三种入口）。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖关系</b>：
 *     <ul>
 *       <li>内部调用 {@link TurnIntentResolver#isConversationalNoise(String)}；</li>
 *       <li>构造并填充 {@link SourceMessage} 内存对象；无数据库表读写与外部网络接口调用。</li>
 *     </ul>
 *   </li>
 * </ul>
 */
public final class ChatMessageNormalizer {
    /** 私有构造方法，禁止外部实例化纯静态工具类 */
    private ChatMessageNormalizer() {}

    /**
     * 微信聊天时间戳行匹配正则：
     * 支持可选日期前缀（如 {@code 2026-09-30}、{@code 9月30日}、{@code 今天/昨天/前天/星期X}）、可选时段词（{@code 上午/下午/晚上}）及必填的 {@code HH:mm} 时分格式。
     */
    private static final Pattern TIME = Pattern.compile("^(?:\\d{4}[年/.-]\\s*\\d{1,2}[月/.-]\\s*\\d{1,2}[日号]?|\\d{1,2}月\\d{1,2}日|今天|昨天|前天|星期[一二三四五六日天])?\\s*(?:上午|下午|晚上)?\\s*\\d{1,2}:\\d{2}\\s*$");

    /**
     * 常见办公文档与压缩包扩展名匹配正则（忽略大小写），用于识别未带 {@code [文件]} 前缀的裸文件名文本行。
     */
    private static final Pattern FILE = Pattern.compile("(?i)^.+\\.(?:docx?|docm|pdf|wps|xlsx?|xlsm|pptx?|pptm|txt|zip|rar|7z)\\s*$");

    /**
     * 判断单行文本是否代表文件消息或待印文档名称
     * <p>
     * 核心业务逻辑步骤：当文本以 {@code [文件]}、{@code 【文件】} 开头，或整行匹配 {@link #FILE} 支持的文档/压缩包扩展名时返回 {@code true}。
     * <p>
     * 事务/权限/校验：无（纯静态字符串判定方法，无 {@code @Transactional}、无安全/校验注解）。
     * <p>
     * 边界情况：未做空值防护，入参 {@code text} 为 {@code null} 时会抛出 {@link NullPointerException}，调用方需确保传入非空字符串。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类 {@link #normalize(String)}、{@link #add(List, String, String, String)}；</li>
     *   <li>内部依赖：无（使用常量正则 {@link #FILE}）；</li>
     *   <li>下游交互：无数据库与外部接口调用；</li>
     *   <li>返回流向：在 {@link #normalize} 中阻止文件名被误判为发送人，在 {@link #add} 中决定消息类型 {@code type}（{@code "file"} 或 {@code "text"}）及重复文件卡子行过滤。</li>
     * </ul>
     *
     * @param text 待判定的单行文本（非 {@code null}，建议已 {@code trim()}）
     * @return {@code true} 表示文件消息，{@code false} 表示普通文本或元数据行
     */
    public static boolean isFile(String text) { return text.startsWith("[文件]") || text.startsWith("【文件】") || FILE.matcher(text).matches(); }

    /**
     * 剥离微信文件消息前缀，还原纯净文件名（含扩展名）
     * <p>
     * 核心业务逻辑步骤：使用正则去除行首的 {@code [文件]}、{@code 【文件】}、{@code 文件:}、{@code 附件:} 及紧随的空白字符，并对结果执行 {@code trim()}。
     * <p>
     * 事务/权限/校验：无（纯静态字符串清洗方法）。
     * <p>
     * 边界情况：未做空值防护，入参 {@code text} 为 {@code null} 时会抛出 {@link NullPointerException}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类 {@link #add(List, String, String, String)}、{@link ChatPrefillParser#parse(String, List)}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无数据库与外部接口调用；</li>
     *   <li>返回流向：返回至 {@link ChatPrefillParser} 作为任务 {@code originalDocName} 与去后缀后的 {@code printName} 来源。</li>
     * </ul>
     *
     * @param text 原始文件消息文本或文件标题行（非 {@code null}）
     * @return 去除前缀与首尾空白后的文件名字符串
     */
    public static String fileName(String text) { return text.replaceFirst("^(?:\\[文件\\]|【文件】|文件[:：]|附件[:：])\\s*", "").trim(); }

    /**
     * 将原始聊天文本归一化为按消息顺序排列的 {@link SourceMessage} 列表
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>统一换行符（{@code \r\n} / {@code \r} → {@code \n}）并按行切分；</li>
     *   <li>逐行前瞻（Skip 空行定位下一个非空行 {@code next}）：
     *     <ul>
     *       <li>若下一行匹配 {@link #TIME}，且当前行既不是文件、也不是礼貌/追问噪音、也不含打印指令关键词（防止将无发送人行的打印要求误判为姓名），则判定当前行为 {@code sender}、下一行为 {@code time}，先提交此前累积的 {@code body}，进入 {@code structured = true} 状态；</li>
     *       <li>否则若当前行本身匹配 {@link #TIME}，先提交此前累积的 {@code body} 并更新 {@code time}；</li>
     *       <li>若已处于 {@code structured} 模式，则将当前行追加到消息体缓冲区 {@code body}，保留多行消息块边界；</li>
     *       <li>若尚未检测到任何“发送人+时间”信封（如 OCR 识别文本或裸贴对话），则按单行独立调用 {@link #add} 产出消息，避免整段合并。</li>
     *     </ul>
     *   </li>
     *   <li>循环结束后刷新提交末尾残留的 {@code body}。</li>
     * </ol>
     * <p>
     * 事务、权限与参数校验：
     * <ul>
     *   <li>事务控制：无 {@code @Transactional}（纯内存文本解析）；</li>
     *   <li>权限校验：无安全注解，由上游 {@code EduPrintRecordController#ocrParse} / {@code textParse} 鉴权；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}；本方法要求 {@code text != null}（空字符串会返回空列表；传入 {@code null} 将抛出 {@link NullPointerException}，由 {@link ChatPrefillParser#parse(String)} 负责判空兜底）。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /edu/record/ocr-parse} → {@code EduPrintRecordController#ocrParse} → {@code EduOcrServiceImpl#parseScreenshot}；{@code POST /edu/record/text-parse} → {@code EduPrintRecordController#textParse} → {@code EduOcrServiceImpl#extractInfoFromText} → {@link ChatPrefillParser#parse(String)}；</li>
     *   <li>内部依赖：本类 {@link #isFile(String)}、{@link #add(List, String, String, String)}、{@link TurnIntentResolver#isConversationalNoise(String)}；</li>
     *   <li>下游交互：无数据库与外部接口调用；</li>
     *   <li>返回流向：返回 {@link List}&lt;{@link SourceMessage}&gt; 至 {@code EduOcrServiceImpl#parseScreenshot}（补充 {@code operator} 标记）或 {@link ChatPrefillParser#parse(String, List)} 执行任务抽取与意图绑定。</li>
     * </ul>
     *
     * @param text 原始微信聊天记录或 OCR 拓扑重组后的文本（非 {@code null}）
     * @return 归一化后的 {@link SourceMessage} 顺序列表；空文本或全空行输入时返回空列表
     */
    public static List<SourceMessage> normalize(String text) {
        List<SourceMessage> result = new ArrayList<>();
        // 统一 Windows/Mac/Linux 换行符，确保按 \n 切分与后续前瞻索引一致
        String[] lines = text.replace("\r\n", "\n").replace('\r', '\n').split("\n");
        String sender = null, time = null;
        StringBuilder body = new StringBuilder();
        boolean structured = false;
        for (int i=0; i<lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty()) continue;
            // 跳过发送人与时间戳之间可能夹杂的空行，用于探测标准微信导出/复制格式的“姓名 + 时间”信封头
            int next = i+1;
            while (next<lines.length && lines[next].isBlank()) next++;
            // 仅当下一行是时间戳，且当前行不像文件名、闲聊噪音或打印指令时，才认定当前行是发送人姓名
            if (next<lines.length && TIME.matcher(lines[next].trim()).matches() && !isFile(line) && !TurnIntentResolver.isConversationalNoise(line)
                    && !line.matches(".*(?:份|打印|帮忙|单面|双面).*")) {
                add(result, body.toString(), sender, time);
                body.setLength(0);
                sender = line; time = lines[next].trim(); i = next; structured = true;
            } else if (TIME.matcher(line).matches()) {
                add(result, body.toString(), sender, time); body.setLength(0); time = line;
            } else if (structured) {
                if (!body.isEmpty()) body.append('\n');
                body.append(line);
            } else {
                // OCR / manually pasted text without sender-time envelopes.
                add(result, line, sender, time);
            }
        }
        add(result, body.toString(), sender, time);
        return result;
    }

    /**
     * 将累积的单条或跨行消息文本拆解并追加到标准消息列表
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>若 {@code body} 为空白则直接跳过；</li>
     *   <li>若 {@code body} 含换行符，则按行拆分并递归调用本方法逐行入列（防止同一信封下先发文件紧跟文字指令时被粘连成一条），同时借助 {@code previousFile} 剔除微信复制文件卡片时紧随其后的重复文件名与文件体积行（如 {@code 15.1K}、{@code 2.3 MB}）；</li>
     *   <li>对单行消息构造 {@link SourceMessage}，赋予递增序号 {@code order} 与局部 ID（{@code "m" + order}），按首行是否为文件标记为 {@code "file"} 或 {@code "text"}。</li>
     * </ol>
     * <p>
     * 事务/权限/校验：无（私有静态辅助方法）。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类 {@link #normalize(String)} 及自身递归调用；</li>
     *   <li>内部依赖：本类 {@link #isFile(String)}、{@link #fileName(String)}；</li>
     *   <li>下游交互：创建 {@link SourceMessage} 实例并写入 {@code out} 集合，无数据库与外部接口调用；</li>
     *   <li>返回流向：无返回值，直接追加元素到 {@code out} 列表供 {@link #normalize(String)} 返回。</li>
     * </ul>
     *
     * @param out    输出消息列表容器（非 {@code null}，可变集合）
     * @param body   待入列的消息文本内容（允许空白或含多行）
     * @param sender 当前上下文发送人姓名，未识别时为 {@code null}
     * @param time   当前上下文时间戳字符串，未识别时为 {@code null}
     */
    private static void add(List<SourceMessage> out, String body, String sender, String time) {
        if (body.isBlank()) return;
        if (body.contains("\n")) {
            // Plain copies can omit repeated envelopes. Do not let a file swallow following instructions.
            String previousFile = null;
            for (String line : body.split("\n")) {
                // 复制桌面端微信文件卡片时，常附带“重复文件名”或“文件大小”两行噪音，紧跟文件行时予以跳过
                if (previousFile != null && (line.trim().equals(previousFile) || line.matches("(?i)^[0-9.]+\\s*(?:KB|MB|GB|K|M)$"))) continue;
                add(out, line, sender, time);
                previousFile = isFile(line) ? fileName(line) : null;
            }
            return;
        }

        // A copied card may repeat its filename below [文件]; retain raw body, classify first line.
        SourceMessage m = new SourceMessage();
        m.setOrder(out.size()); m.setId("m" + out.size()); m.setSender(sender); m.setTime(time);
        m.setText(body); m.setType(isFile(body.lines().findFirst().orElse("")) ? "file" : "text"); out.add(m);
    }
}
