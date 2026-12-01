package com.doupi.edu.service.impl.ocr;

import com.doupi.edu.domain.dto.EduPrintOcrResult;
import com.doupi.edu.domain.dto.EduPrintOcrResult.PrintTaskItem;
import com.doupi.edu.domain.dto.EduPrintOcrResult.SourceMessage;
import java.util.*;
import java.util.regex.*;

/**
 * 聊天消息确定性文印意图绑定与预填任务解析器
 * <p>
 * 所属模块：doupi-edu（教务管理 - 文印登记与智能预填子模块）<br>
 * 所属分层：ServiceImpl（核心确定性槽位抽取与任务绑定引擎，位于 {@code com.doupi.edu.service.impl.ocr}）
 * </p>
 *
 * <h3>核心职责与整体功能定位</h3>
 * 基于标准化后的 {@link SourceMessage} 序列，按“会话 + 发送人 + 日期”隔离上下文，以确定性规则将文件消息与印刷指令
 * （份数、单双面、页数/页码范围、纸张规格、特殊备注）精确配对，生成结构化文印预填任务队列 {@link PrintTaskItem}；
 * 严格遵循“不编造默认登记值”原则，对未知信息留空并生成可追溯的字段证据映射与人工复核原因提示。
 *
 * <h3>依赖的核心组件 / 工具 / 第三方库</h3>
 * <ul>
 *   <li>数据模型：{@link EduPrintOcrResult}、{@link PrintTaskItem}、{@link SourceMessage}；</li>
 *   <li>同包协作组件：{@link ChatMessageNormalizer}（消息归一化与文件名剥离）、{@link TurnIntentResolver}（闲聊噪音过滤与份数提取）；</li>
 *   <li>JDK 标准库：{@link java.util.List}、{@link java.util.Map}、{@link java.util.HashMap}、{@link java.util.LinkedHashMap}、{@link java.util.Locale}、{@link java.util.Objects}、{@link java.util.regex.Pattern} / {@link java.util.regex.Matcher}。</li>
 * </ul>
 *
 * <h3>业务定位与适用场景</h3>
 * 作为校园文印登记“截图 OCR / 纯文本粘贴 / 微信导出目录结构化解析”三大入口共用的核心意图解析引擎，
 * 解决多文件并发发送、后置补全份数、前置指令接文件、“其余/另外/各/都”等代词指代、点名修改及缺失附件排查等复杂日常办公对话场景。
 *
 * <h3>【调用总览】</h3>
 * <ul>
 *   <li><b>上游调用方</b>：
 *     <ul>
 *       <li>{@code com.doupi.edu.service.impl.EduOcrServiceImpl#extractInfoFromText(String)}（调用 {@link #parse(String)}，对应 {@code POST /edu/record/text-parse}）；</li>
 *       <li>{@code com.doupi.edu.service.impl.EduOcrServiceImpl#parseScreenshot(org.springframework.web.multipart.MultipartFile)}（调用 {@link #parse(String, List)}，对应 {@code POST /edu/record/ocr-parse}）；</li>
 *       <li>{@link WechatExportStructuredParser#parse(com.doupi.edu.domain.dto.WechatStructuredParseRequest)}（按会话独立调用 {@link #parse(String, List)}，对应 {@code POST /edu/record/structured-parse}）。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖关系</b>：
 *     <ul>
 *       <li>内部调用 {@link ChatMessageNormalizer#normalize(String)}、{@link ChatMessageNormalizer#fileName(String)}、{@link TurnIntentResolver#isConversationalNoise(String)}、{@link TurnIntentResolver#parsePrintCount(String)}；</li>
 *       <li>构造并填充 {@link EduPrintOcrResult}、{@link PrintTaskItem} 内存对象；无直接数据库表读写与外部 HTTP 接口调用（上层 {@code EduOcrServiceImpl} 会基于本类结果查询 {@code edu_teacher} 与 {@code edu_print_record}）。</li>
 *     </ul>
 *   </li>
 * </ul>
 */
public final class ChatPrefillParser {
    /** 私有构造方法，禁止外部实例化纯静态解析器 */
    private ChatPrefillParser() {}

    /** 页码范围正则（如 {@code 1-5页}、{@code 2至8页}），用于计算需印页数并在抽取份数前提前剥离，防止页码被误识别为打印份数 */
    private static final Pattern RANGE = Pattern.compile("(\\d+)\\s*[-—–~至到]\\s*(\\d+)\\s*页");

    /**
     * 解析纯聊天文本并生成文印预填结果（内部自动执行消息归一化）
     * <p>
     * 核心业务逻辑步骤：若 {@code text} 为 {@code null} 则兜底为空串后交由 {@link ChatMessageNormalizer#normalize(String)} 转为 {@link SourceMessage} 列表，再委托 {@link #parse(String, List)} 完成任务绑定。
     * <p>
     * 事务、权限与参数校验：
     * <ul>
     *   <li>事务控制：无 {@code @Transactional}（纯内存解析）；</li>
     *   <li>权限校验：无安全注解，由上游 {@code EduPrintRecordController#textParse} 校验 {@code edu:record:add} 权限；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}；对 {@code text == null} 安全兜底返回 {@code success = false} 的空任务结果。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /edu/record/text-parse} → {@code EduPrintRecordController#textParse} → {@code EduOcrServiceImpl#extractInfoFromText(String)}；</li>
     *   <li>内部依赖：{@link ChatMessageNormalizer#normalize(String)} → 本类 {@link #parse(String, List)}；</li>
     *   <li>下游交互：无直接数据库或外部接口调用；</li>
     *   <li>返回流向：返回 {@link EduPrintOcrResult} 至 {@code EduOcrServiceImpl#extractInfoFromText} 继续执行教师匹配与历史查重。</li>
     * </ul>
     *
     * @param text 原始微信聊天记录纯文本，允许为 {@code null} 或空串
     * @return {@link EduPrintOcrResult} 解析与预填结果对象（永不为 {@code null}）
     */
    public static EduPrintOcrResult parse(String text) {
        return parse(text, ChatMessageNormalizer.normalize(text == null ? "" : text));
    }

    /**
     * 基于已归一化的 {@link SourceMessage} 序列执行确定性文印意图绑定与任务列表构建
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li><b>初始化上下文</b>：创建 {@link EduPrintOcrResult}，写入 {@code rawText} 与 {@code messages}，建立按 {@code conversationId|sender|day} 隔离的 {@link BindingContext} 映射表及 {@code messageById} 索引；</li>
     *   <li><b>文件消息处理</b>：遇到 {@code type = "file"} 时，若前一轮指令已完成（{@code afterDirective}）则开启新一轮文件批；优先承接前置待匹配指令任务 {@code pending}，否则新建 {@link PrintTaskItem}；修复 OCR 折行导致的 {@code 次.docx/(2).docx} 文件名，设置原名/去后缀名、会话信息与附件就绪/缺失状态，并写入证据索引；</li>
     *   <li><b>指令消息过滤与槽位提取</b>：跳过 {@code operator}/{@code context} 消息与闲聊噪音；剥离页码范围后抽取份数 {@code count}、单双面 {@code side}、页码范围 {@code hasRange}、纸张规格（A3/A4/8K/16K）、显式页数及特殊备注关键词；无任何文印语义的消息直接跳过；</li>
     *   <li><b>目标任务关联决策（优先级从高到低）</b>：
     *     <ul>
     *       <li>若出现“另外/其余/剩下”则匹配当前批中尚未被指令覆盖的文件并校验期望数量是否一致；</li>
     *       <li>若出现“各/每/全部/都/这两个/这些”则批量绑定当前批全部文件；</li>
     *       <li>多文件后紧跟无限定词指令时保守全选并标记歧义；单文件或带“这个/这份/该/也是/又/再”时关联最近文件；</li>
     *       <li>若当前为前置新打印指令（紧邻下一条是文件且已匹配任务已有份数），清空目标并标记歧义，待后续文件消息或兜底处理；</li>
     *       <li>若正文唯一点名包含当前批某个材料的 {@code printName}，直接覆盖为精确点名绑定并清除歧义；</li>
     *       <li>若仍无目标，尝试复用未闭合的 {@code pending} 任务，否则新建“缺少材料名称”的待补全任务；</li>
     *     </ul>
     *   </li>
     *   <li><b>槽位回填与复核原因收敛</b>：向命中的所有目标任务写入份数、单双面（排除局部“第N页”修饰误覆盖全局）、页数、纸张、备注与证据；遍历所有任务补齐“份数/页数/单双面未知”等复核原因，并从 {@code sourceMessageIds} 聚合生成原始 {@code sourceMessageId}（优先取首个文件消息原始 ID）；</li>
     *   <li><b>汇总返回字段</b>：填充 {@code taskList}、首任务顶层兼容字段、{@code documentList}、{@code success} 及 {@code msg}。</li>
     * </ol>
     * <p>
     * 事务、权限与参数校验：
     * <ul>
     *   <li>事务控制：无 {@code @Transactional}（纯内存状态机解析）；</li>
     *   <li>权限校验：无安全注解，由上游 {@code EduPrintRecordController} 各入口鉴权；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}；要求 {@code messages} 非 {@code null}（若传入 {@code null} 将抛出 {@link NullPointerException}）；</li>
     *   <li>异常处理：未显式捕获异常；若消息中的页数/页码数字超出 {@code Long} 范围，{@link Long#parseLong(String)} 可能抛出 {@link NumberFormatException}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类 {@link #parse(String)}（{@code POST /edu/record/text-parse}）、{@code EduOcrServiceImpl#parseScreenshot}（{@code POST /edu/record/ocr-parse}）、{@code WechatExportStructuredParser#parse}（{@code POST /edu/record/structured-parse}）；</li>
     *   <li>内部依赖：本类 {@link #create(SourceMessage)}、{@link #evidence(PrintTaskItem, String, SourceMessage)}、{@link ChatMessageNormalizer#fileName(String)}、{@link TurnIntentResolver#isConversationalNoise(String)}、{@link TurnIntentResolver#parsePrintCount(String)}；</li>
     *   <li>下游交互：无直接数据库或外部接口调用；返回的 {@link EduPrintOcrResult} 在上层 {@code EduOcrServiceImpl} 中用于联查 {@code edu_teacher} 与 {@code edu_print_record}；</li>
     *   <li>返回流向：返回 {@link EduPrintOcrResult} 至各解析服务或 {@code WechatExportStructuredParser} 进行跨会话汇总与响应封装。</li>
     * </ul>
     *
     * @param text     原始聊天文本（用于回填 {@link EduPrintOcrResult#getRawText()}），允许为 {@code null}
     * @param messages 归一化后的源消息列表（不可为 {@code null}，空列表时返回 {@code success = false} 的空任务结果）
     * @return {@link EduPrintOcrResult} 结构化预填结果，包含 {@code taskList}、{@code messages}、汇总字段及提示文案
     */
    public static EduPrintOcrResult parse(String text, List<SourceMessage> messages) {
        EduPrintOcrResult result = new EduPrintOcrResult();
        result.setRawText(text);
        result.setMessages(messages);
        List<PrintTaskItem> tasks = new ArrayList<>();
        // 按“会话 + 发送人 + 日期”隔离上下文，防止跨天、跨老师或跨会话的文件与指令误绑定
        Map<String, BindingContext> contexts = new HashMap<>();
        Map<String, SourceMessage> messageById = new HashMap<>();
        for (SourceMessage m : messages) {
            if (m.getId() != null) messageById.put(m.getId(), m);
            // 剔除具体时分秒，仅保留日期前缀作为上下文分组键，使同一天内连续消息可互相关联
            String day = m.getTime() == null ? "" : m.getTime().replaceFirst("\\s*(?:上午|下午|晚上)?\\s*\\d{1,2}:\\d{2}.*$", "");
            String convPrefix = m.getConversationId() != null ? m.getConversationId() + "|" : "";
            String key = convPrefix + String.valueOf(m.getSender()) + "|" + day;
            BindingContext binding = contexts.computeIfAbsent(key, ignored -> new BindingContext());
            String body = m.getText() == null ? "" : m.getText();
            if ("file".equals(m.getType())) {
                // 上一批文件已被指令消费后，新发来的文件应开启新批次，避免后续“各/都”指令误波及已完成的历史文件
                if (binding.afterDirective) { binding.files.clear(); binding.afterDirective=false; }
                PrintTaskItem task;
                if (binding.pending != null) { task=binding.pending; binding.pending=null; }
                else { task=create(m); tasks.add(task); }
                // 微信导出目录已提供结构化 fileName 时优先采用，避免文本前缀裁剪破坏真实文件名
                String name = (m.getFileName() != null && !m.getFileName().isBlank())
                        ? m.getFileName()
                        : ChatMessageNormalizer.fileName(body.lines().findFirst().orElse(body));
                // OCR 对长文件名文件卡片折行时，后缀行“（2）.docx”常被误识为“次.docx”，尝试向前拼接上一条短文本恢复完整文件名
                if(m.getFileName() == null && name.matches("(?:次|[（(]2[）)])\\.docx?") && m.getOrder()>0 && m.getOrder()<=messages.size()) {
                    SourceMessage previous=messages.get(m.getOrder()-1);
                    if(previous.getText() != null && previous.getText().length()<=40 && !previous.getText().matches(".*(?:份|打印|老师|谢谢).*")) {
                        name=previous.getText()+name.replaceFirst("^次", "（2）");
                        evidence(task,"printName",previous);
                        task.getReviewReasons().add("文件名由OCR折行推测，请核对");
                    }
                }
                task.setOriginalDocName(name);
                // 还原 HTML 空格实体并去掉最后一个扩展名，作为可读的印刷材料名称
                task.setPrintName(name.replace("&#x20;", " ").replaceFirst("\\.[^.]+$", ""));
                if (m.getConversationId() != null) task.setSourceConversationId(m.getConversationId());
                if (m.getConversationName() != null) task.setSourceConversationName(m.getConversationName());
                if (m.getExportMediaUrl() != null && !m.getExportMediaUrl().isBlank() && !Boolean.TRUE.equals(m.getAttachmentMissing())) {
                    task.setExportMediaUrl(m.getExportMediaUrl());
                    task.setAttachmentRelativePath(m.getAttachmentRelativePath());
                    task.setAttachmentStatus("ready");
                } else {
                    task.setExportMediaUrl(m.getExportMediaUrl());
                    task.setAttachmentRelativePath(m.getAttachmentRelativePath());
                    task.setExportMediaError(m.getExportMediaError());
                    task.setAttachmentStatus("missing");
                    if (Boolean.TRUE.equals(m.getAttachmentMissing()) || m.getExportMediaError() != null || m.getConversationId() != null) {
                        if (!task.getReviewReasons().contains("附件缺失")) {
                            task.getReviewReasons().add("附件缺失");
                        }
                    }
                }
                evidence(task,"printName",m); binding.files.add(task);
                continue;
            }
            // 经办人自己的回复、非文本上下文占位及纯闲聊问询不参与印刷需求槽位提取
            if ("operator".equals(m.getType()) || "context".equals(m.getType()) || TurnIntentResolver.isConversationalNoise(body)) continue;
            // 先移除“1-5页”等页码范围再解析份数，避免范围中的数字被误识别为打印份数
            Long count = TurnIntentResolver.parsePrintCount(RANGE.matcher(body).replaceAll(""));
            String side = body.matches(".*(?:双面|正反面|两面).*") ? "2" : body.contains("单面") ? "1" : null;
            Matcher range = RANGE.matcher(body);
            boolean hasRange = range.find();
            String paper = null;
            // 使用词边界负向环视防止从型号/英文单词内部误匹配纸张规格
            Matcher paperMatch=Pattern.compile("(?i)(?<![a-z0-9])(A[34]|8K|16K)(?![a-z0-9])").matcher(body);
            if(paperMatch.find()) paper=paperMatch.group(1).toUpperCase(Locale.ROOT);
            boolean special = body.matches("(?s).*(?:彩色|彩印|黑白|装订|订书|胶装|骑马钉|不要|取消|第[0-9]+页).*");
            Matcher pages = Pattern.compile("(?:每份|共|总共|一共)\\s*(\\d+)\\s*页").matcher(body);
            Long explicitPages = pages.find() ? Long.parseLong(pages.group(1)) : null;
            // 不含任何文印属性或打印动作词的普通聊天文本直接忽略
            if (count==null && explicitPages==null && side==null && !hasRange && paper==null && !special && !body.matches("(?s).*(?:打印|帮忙打|帮我打).*")) continue;
            List<PrintTaskItem> targets = new ArrayList<>();
            boolean uncertain=false;
            if (body.matches("(?s).*(?:另外|其余|剩下).*")) {
                // 补集指代：绑定当前批次中尚未在上一条指令里被命中的剩余文件
                for(PrintTaskItem t:binding.files) if(!binding.targets.contains(t)) targets.add(t);
                int wanted=body.matches("(?s).*(?:两个|两份|2个).*" ) ? 2 : body.matches("(?s).*(?:另外个|另一个|另外一个).*" ) ? 1 : targets.size();
                uncertain=targets.size()!=wanted;
            } else if (body.contains("各") || body.contains("每") || body.contains("全部") || body.contains("都") || body.contains("这两个") || body.contains("这些")) {
                targets.addAll(binding.files);
                if(body.contains("这两个") && targets.size()!=2) uncertain=true;
            } else if(!binding.files.isEmpty()) {
                // An unqualified instruction after a file group is a group suggestion, not a fact.
                if(binding.files.size()>1 && !body.matches("(?s).*(?:这个|这份|该|也是|又|再).*")) {
                    targets.addAll(binding.files); uncertain=true;
                } else targets.add(binding.files.get(binding.files.size()-1));
            }
            // A new preposed request followed immediately by a file, after a completed request.
            if(count!=null && body.matches("(?s).*(?:打印|打|印).*") && !body.matches("(?s).*(?:改成|改为|改打|改印|不是|还是|加印|追加).*") && m.getOrder()+1<messages.size()
                    && "file".equals(messages.get(m.getOrder()+1).getType())
                    && !targets.isEmpty() && targets.get(0).getPrintCount()!=null) {
                targets.clear(); uncertain=true;
            }
            // Named references beat proximity when the name uniquely identifies a current material.
            List<PrintTaskItem> named=new ArrayList<>();
            for(PrintTaskItem t:binding.files) if(t.getPrintName()!=null && body.contains(t.getPrintName())) named.add(t);
            if(named.size()==1) {targets=named; uncertain=false;}
            // 若未匹配到已有文件但存在悬空前置指令任务（且不冲突覆盖已有份数），则继续向该悬空任务累加槽位
            if(targets.isEmpty() && binding.pending != null && (count == null || binding.pending.getPrintCount() == null)) targets.add(binding.pending);
            if(targets.isEmpty()) {
                PrintTaskItem task=create(m); tasks.add(task); targets.add(task); binding.pending=task;
                task.getReviewReasons().add("缺少材料名称，请对照聊天填写");
            }
            for(PrintTaskItem task:targets) {
                if(uncertain) task.getReviewReasons().add("指令关联存在歧义，请确认对应材料");
                if(body.contains("昨天") || body.contains("上次")) task.getReviewReasons().add("涉及其他日期的材料，请确认");
                if(count!=null) {task.setPrintCount(count); evidence(task,"printCount",m);}
                // 当句子针对特定页（如“第5页单面”）下发要求时，不覆盖整份材料的全局单双面属性，而是保留到备注
                if(side!=null && !body.matches("(?s).*第[0-9]+页.*")) {task.setPrintSide(side); evidence(task,"printSide",m);}
                if(explicitPages!=null) {task.setPageCount(explicitPages); evidence(task,"pageCount",m);}
                if(paper!=null) {task.setPaperType(paper); evidence(task,"paperType",m);}
                if(hasRange) {
                    long first=Long.parseLong(range.group(1)), last=Long.parseLong(range.group(2));
                    if(first>0 && last>=first) { task.setPageCount(last-first+1); evidence(task,"pageCount",m); }
                    else task.getReviewReasons().add("页码范围无效，请核对");
                }
                if(hasRange || special || body.contains("格式") || body.contains("替换") || body.contains("改用")) {
                    task.setRemark(task.getRemark()==null ? body : task.getRemark()+"；"+body); evidence(task,"remark",m);
                    if(body.contains("格式") || body.contains("替换") || body.contains("改用")) task.getReviewReasons().add("请确认是否替代之前的材料");
                    if(body.contains("取消") || body.contains("不要打印")) task.getReviewReasons().add("可能已取消打印，请核对后跳过或登记");
                }
                evidence(task,"instruction",m);
            }
            binding.targets=targets; binding.afterDirective=true;
        }
        // 后处理阶段：统一核查未知必填槽位并回溯聚合最精准的原始来源消息 ID
        for(PrintTaskItem task:tasks) {
            if(task.getOriginalDocName()!=null) task.getReviewReasons().remove("缺少材料名称，请对照聊天填写");
            if(task.getPrintCount()==null) task.getReviewReasons().add("份数未知");
            if(task.getPageCount()==null) task.getReviewReasons().add("页数未知");
            if(task.getPrintSide()==null) task.getReviewReasons().add("单双面未知");
            if(task.getSourceMessageId() == null && task.getSourceMessageIds() != null && !task.getSourceMessageIds().isEmpty()) {
                String primaryRawId = null;
                List<String> rawIds = new ArrayList<>();
                for (String mid : task.getSourceMessageIds()) {
                    SourceMessage sm = messageById.get(mid);
                    if (sm != null) {
                        if (task.getSourceConversationId() == null && sm.getConversationId() != null) {
                            task.setSourceConversationId(sm.getConversationId());
                        }
                        if (task.getSourceConversationName() == null && sm.getConversationName() != null) {
                            task.setSourceConversationName(sm.getConversationName());
                        }
                        String rid = sm.getRawMessageId() != null ? sm.getRawMessageId() : sm.getId();
                        if (rid != null && !rawIds.contains(rid)) rawIds.add(rid);
                        if ("file".equals(sm.getType()) && primaryRawId == null) {
                            primaryRawId = rid;
                        }
                    }
                }
                // 优先取文件消息的原始消息 ID 作为查重主键，保证同文件重入时稳定幂等；无文件时拼接相关文本原始 ID
                if (primaryRawId != null) {
                    task.setSourceMessageId(primaryRawId);
                } else if (!rawIds.isEmpty()) {
                    task.setSourceMessageId(String.join(",", rawIds));
                }
            }
        }
        result.setTaskList(tasks); result.setFirstUnregisteredIndex(0);
        if(!tasks.isEmpty()) {
            // 顶层汇总字段兼容旧版单任务表单接口契约，默认映射队列首条任务
            PrintTaskItem first=tasks.get(0);
            result.setPrintName(first.getPrintName()); result.setPrintCount(first.getPrintCount());
            result.setPageCount(first.getPageCount()); result.setPrintSide(first.getPrintSide());
            result.setPaperType(first.getPaperType()); result.setTimeSnippet(first.getTimeSnippet());
        }
        result.setDocumentList(tasks.stream().map(PrintTaskItem::getOriginalDocName).filter(Objects::nonNull).toList());
        result.setSuccess(!tasks.isEmpty());
        result.setMsg(tasks.isEmpty()?"未发现打印需求或材料":"请对照当天聊天逐条核对，未知信息已留空");
        return result;
    }

    /**
     * 同一会话/发送人/日期维度下的意图绑定状态容器
     * <p>
     * 所属模块：doupi-edu（教务管理 - 文印智能预填子模块）<br>
     * 所属分层：Entity/Domain/DTO/VO（内部静态上下文状态结构，无对应数据库表）
     * </p>
     */
    private static class BindingContext {
        /** 当前活跃批次内累积的文件型打印任务列表（遇到新指令后由 {@link #afterDirective} 触发下一批清空） */
        final List<PrintTaskItem> files = new ArrayList<>();
        /** 最近一条打印指令实际绑定的目标任务集合，用于“另外/其余/剩下”求补集 */
        List<PrintTaskItem> targets = new ArrayList<>();
        /** 先说打印要求后发文件时生成的悬空待绑定任务；等待紧随其后的文件消息认领并补全材料名 */
        PrintTaskItem pending;
        /** 标志位：最近是否刚处理过一条指令，用于判定下一条文件消息是否开启全新文件批次 */
        boolean afterDirective;
    }

    /**
     * 基于源消息初始化一个空白 {@link PrintTaskItem} 候选任务对象
     * <p>
     * 核心业务逻辑步骤：生成 {@code "task-" + m.getId()} 任务 ID，回填发送人、时间片段、来源会话信息，初始化 {@code sourceMessageIds}、{@code fieldEvidence} 与 {@code reviewReasons} 空集合，并将附件状态默认置为 {@code "missing"}。
     * <p>
     * 事务/权限/校验：无（私有静态工厂方法）。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类 {@link #parse(String, List)}；</li>
     *   <li>内部依赖：无（调用 {@link PrintTaskItem} 与 {@link SourceMessage} Getter/Setter）；</li>
     *   <li>下游交互：无数据库与外部接口调用；</li>
     *   <li>返回流向：返回新创建的 {@link PrintTaskItem} 写入解析任务列表 {@code tasks}。</li>
     * </ul>
     *
     * @param m 触发创建该任务的源聊天消息对象（不可为 {@code null}）
     * @return 初始化完成且附带基础来源信息的 {@link PrintTaskItem} 实例
     */
    private static PrintTaskItem create(SourceMessage m) {
        PrintTaskItem task=new PrintTaskItem(); task.setTaskId("task-"+m.getId()); task.setSender(m.getSender());
        task.setTimeSnippet(m.getTime()); task.setSourceMessageIds(new ArrayList<>());
        task.setFieldEvidence(new LinkedHashMap<>()); task.setReviewReasons(new ArrayList<>());
        task.setSourceConversationId(m.getConversationId());
        task.setSourceConversationName(m.getConversationName());
        task.setAttachmentStatus("missing"); return task;
    }

    /**
     * 为打印任务的指定字段登记消息级溯源证据
     * <p>
     * 核心业务逻辑步骤：将 {@code m.getId()} 去重追加至任务的 {@code sourceMessageIds} 列表，同时在 {@code fieldEvidence} 中按字段名累加该消息 ID。
     * <p>
     * 事务/权限/校验：无（私有静态辅助方法）。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类 {@link #parse(String, List)}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无数据库与外部接口调用；</li>
     *   <li>返回流向：无返回值，直接更新 {@code t} 的来源消息集合与字段证据映射供前端高亮核对。</li>
     * </ul>
     *
     * @param t     待追加证据的打印任务对象（不可为 {@code null}）
     * @param field 被赋值或修改的字段键名（如 {@code "printName"}、{@code "printCount"}、{@code "instruction"}）
     * @param m     提供该字段依据的源聊天消息对象（不可为 {@code null}）
     */
    private static void evidence(PrintTaskItem t,String field,SourceMessage m) {
        if(!t.getSourceMessageIds().contains(m.getId())) t.getSourceMessageIds().add(m.getId());
        t.getFieldEvidence().computeIfAbsent(field,k->new ArrayList<>()).add(m.getId());
    }
}
