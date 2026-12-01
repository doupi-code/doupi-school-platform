package com.doupi.cms.domain;

import com.doupi.common.annotation.Excel;
import com.doupi.common.core.domain.BaseEntity;

/**
 * 官网常见问答实体类（映射数据库表 {@code doupi_cms_faq}）
 * <p>
 * 所属分层：Entity/Domain/DTO/VO（持久化领域实体）<br>
 * 所属模块：{@code doupi-cms}（官网门户内容管理模块）
 * </p>
 * <p>
 * 核心职责与业务定位：
 * <ul>
 *   <li>承载校园官网“常见问答（FAQ）”频道的结构化问答记录，用于招生、收费、课程体系、封闭管理、住宿保障、心理护航等高频咨询问题的统一维护与对外展示。</li>
 *   <li>同时承担后台管理端（CRUD 列表查询、条件检索、新增、编辑、Excel 导出）与官网游客端（免登录公开展示）的数据载体角色。</li>
 * </ul>
 * </p>
 * <p>
 * 核心依赖：
 * <ul>
 *   <li>{@link BaseEntity}：提供序列化能力（{@code Serializable}）及 {@code createTime}、{@code updateTime}、{@code createBy}、{@code updateBy}、{@code remark}、{@code params} 等通用实体属性；本实体在 {@code CmsFaqMapper.xml} 中映射并持久化 {@code create_time} 与 {@code update_time}。</li>
 *   <li>{@link Excel}：标注参与后台 Excel 导入导出转换的业务字段及状态字典映射规则。</li>
 * </ul>
 * </p>
 * <p>
 * 适用场景：
 * <ul>
 *   <li>管理后台运维人员维护官网招生问答内容、调整展示顺序及控制上下架显隐状态。</li>
 *   <li>官网前端免登录拉取已上架（{@code status = "0"}）的常见问答列表并按分类分组展示。</li>
 * </ul>
 * </p>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ul>
 *       <li>管理后台控制器：{@code com.doupi.cms.controller.CmsPortalController}（{@code GET /cms/faq/list}、{@code GET /cms/faq/{faqId}}、{@code POST /cms/faq}、{@code PUT /cms/faq}、{@code DELETE /cms/faq/{faqIds}}）</li>
 *       <li>公开门户控制器：{@code com.doupi.cms.controller.CmsPublicController}（{@code GET /api/public/v1/cms/faqs}，强制设置 {@code status="0"} 过滤隐藏项）</li>
 *       <li>业务层接口与实现：{@code com.doupi.cms.service.ICmsPortalService} / {@code com.doupi.cms.service.impl.CmsPortalServiceImpl}（{@code selectFaqList}、{@code selectFaqById}、{@code insertFaq}、{@code updateFaq}、{@code deleteFaqByIds}）</li>
 *       <li>持久层接口：{@code com.doupi.cms.mapper.CmsFaqMapper}</li>
 *     </ul>
 *   </li>
 *   <li>下游依赖关系：
 *     <ul>
 *       <li>父类依赖：{@code com.doupi.common.core.domain.BaseEntity}</li>
 *       <li>注解依赖：{@code com.doupi.common.annotation.Excel}</li>
 *       <li>数据库映射：{@code CmsFaqMapper.xml}（{@code resultMap="CmsFaqResult"}） → MySQL 表 {@code doupi_cms_faq}</li>
 *     </ul>
 *   </li>
 * </ul>
 * </p>
 * 
 * @author doupi
 */
public class CmsFaq extends BaseEntity
{
    /** 序列化版本号，保障跨进程/缓存传输时反序列化兼容性 */
    private static final long serialVersionUID = 1L;

    /**
     * 问答主键 ID
     * <p>
     * 对应数据库字段：{@code doupi_cms_faq.faq_id}（{@code BIGINT NOT NULL AUTO_INCREMENT}，主键）。<br>
     * 新增入库时由 MyBatis {@code useGeneratedKeys="true" keyProperty="faqId"} 自动回填自增主键值。
     * </p>
     */
    private Long faqId;

    /**
     * 问答业务分类
     * <p>
     * 对应数据库字段：{@code doupi_cms_faq.category}（{@code VARCHAR(32) NOT NULL}）。<br>
     * 常见业务枚举/字典值：{@code 报名}、{@code 费用}、{@code 课程}、{@code 管理}、{@code 住宿}、{@code 心理}。<br>
     * 在 {@code CmsFaqMapper.xml#insertFaq} 中通过 {@code coalesce(#{category}, '报名')} 兜底默认分类为 {@code "报名"}；列表查询支持精确等值过滤。
     * 标注 {@link Excel} 注解，导出列名为“分类”。
     * </p>
     */
    @Excel(name = "分类")
    private String category;

    /**
     * 咨询问题标题
     * <p>
     * 对应数据库字段：{@code doupi_cms_faq.question}（{@code VARCHAR(255) NOT NULL}）。<br>
     * 用于展示家长及考生高频咨询的问题文案；列表查询时支持前后模糊匹配（{@code LIKE CONCAT('%', #{question}, '%')}）。
     * 标注 {@link Excel} 注解，导出列名为“咨询问题”。
     * </p>
     */
    @Excel(name = "咨询问题")
    private String question;

    /**
     * 官方规范答复内容
     * <p>
     * 对应数据库字段：{@code doupi_cms_faq.answer}（{@code TEXT NOT NULL}）。<br>
     * 存储学校官方口径的详细解答正文，支持较长文本说明；未标注 {@link Excel}，默认不参与简表 Excel 导出。
     * </p>
     */
    private String answer;

    /**
     * 展示状态开关
     * <p>
     * 对应数据库字段：{@code doupi_cms_faq.status}（{@code CHAR(1) DEFAULT '0'}）。<br>
     * 字典值说明：{@code "0"} = 显示（公开可见），{@code "1"} = 隐藏（仅后台可见，不对外透出）。<br>
     * 新增入库时在 SQL 中通过 {@code coalesce(#{status}, '0')} 默认设为显示；公开接口 {@code CmsPublicController.getFaqs} 会强制覆盖为 {@code "0"} 防止未审核或已下架问答泄露。
     * 标注 {@link Excel} 注解，导出时通过 {@code readConverterExp = "0=显示,1=隐藏"} 转换为中文文案。
     * </p>
     */
    @Excel(name = "状态", readConverterExp = "0=显示,1=隐藏")
    private String status;

    /**
     * 显示排序权重
     * <p>
     * 对应数据库字段：{@code doupi_cms_faq.sort_order}（{@code INT DEFAULT 0}）。<br>
     * 排序规则：数值越小越靠前；{@code CmsFaqMapper.xml#selectFaqList} 按 {@code sort_order asc, faq_id desc} 排序；新增时若为空则在 SQL 中通过 {@code coalesce(#{sortOrder}, 0)} 兜底为 {@code 0}。
     * </p>
     */
    private Integer sortOrder;

    /**
     * 获取问答主键 ID。
     * <p>
     * 业务逻辑：直接返回当前实体持有的 {@code faqId} 字段值。<br>
     * 事务/权限/校验：纯 POJO 读取方法，不涉及事务（无 {@code @Transactional}）、不涉及权限校验（无 {@code @PreAuthorize}/{@code @Anonymous}）、不涉及参数校验（无 {@code @Validated}/{@code @Valid}）。<br>
     * 异常与边界：不抛出异常；新增尚未落库前可能返回 {@code null}。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis 参数解析（{@code CmsFaqMapper.updateFaq}）、Jackson JSON 序列化（{@code CmsPortalController.listFaq}/{@code getFaq}、{@code CmsPublicController.getFaqs}）。</li>
     *   <li>内部依赖：无（直接读取成员变量 {@code faqId}）。</li>
     *   <li>下游交互：在 {@code CmsFaqMapper.xml#updateFaq} 中作为 {@code WHERE faq_id = #{faqId}} 更新条件作用于表 {@code doupi_cms_faq}。</li>
     *   <li>返回流向：返回至 MyBatis SQL 绑定器或前端 HTTP JSON 响应体。</li>
     * </ul>
     * </p>
     *
     * @return 问答主键 ID（对应 {@code doupi_cms_faq.faq_id}），未赋值或未落库时为 {@code null}
     */
    public Long getFaqId() { return faqId; }

    /**
     * 设置问答主键 ID。
     * <p>
     * 业务逻辑：将入参 {@code faqId} 赋值给当前实体的 {@code faqId} 字段。<br>
     * 事务/权限/校验：纯 POJO 赋值方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；允许传入 {@code null}（新增场景下由数据库自增生成后回填）。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Spring MVC / Jackson 请求反序列化（{@code PUT /cms/faq}）、MyBatis 结果集映射（{@code CmsFaqResult}）及 {@code insertFaq} 主键回填。</li>
     *   <li>内部依赖：无（直接写入成员变量 {@code faqId}）。</li>
     *   <li>下游交互：写入后的值随实体流转至 {@code CmsPortalServiceImpl.updateFaq} → {@code CmsFaqMapper.updateFaq} → {@code doupi_cms_faq}。</li>
     *   <li>返回流向：无返回值（{@code void}），变更保留在当前对象实例中。</li>
     * </ul>
     * </p>
     *
     * @param faqId 问答主键 ID，非负自增长整型；新增时可为 {@code null}，修改时须为已存在的记录主键
     */
    public void setFaqId(Long faqId) { this.faqId = faqId; }

    /**
     * 获取问答业务分类。
     * <p>
     * 业务逻辑：直接返回当前实体持有的 {@code category} 字段值。<br>
     * 事务/权限/校验：纯 POJO 读取方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；未设置时返回 {@code null}，在动态 SQL 查询中会被忽略过滤条件，在新增 SQL 中会兜底为 {@code "报名"}。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis 参数绑定（{@code selectFaqList}/{@code insertFaq}/{@code updateFaq}）、Jackson 序列化及 Excel 导出工具反射读取。</li>
     *   <li>内部依赖：无（直接读取成员变量 {@code category}）。</li>
     *   <li>下游交互：映射至 {@code doupi_cms_faq.category} 列进行筛选或写入。</li>
     *   <li>返回流向：返回至 MyBatis SQL 执行器、Excel 导出单元格或前端 JSON 响应体。</li>
     * </ul>
     * </p>
     *
     * @return 问答分类名称（如 {@code 报名}/{@code 费用}/{@code 课程}/{@code 管理}/{@code 住宿}/{@code 心理}），未设置时为 {@code null}
     */
    public String getCategory() { return category; }

    /**
     * 设置问答业务分类。
     * <p>
     * 业务逻辑：将入参 {@code category} 赋值给当前实体的 {@code category} 字段。<br>
     * 事务/权限/校验：纯 POJO 赋值方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；允许传入 {@code null} 或空串（查询时表示不按分类过滤，新增时数据库层默认回落为 {@code "报名"}，长度受表字段 {@code VARCHAR(32)} 约束）。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Spring MVC 参数绑定（{@code GET /cms/faq/list}、{@code GET /api/public/v1/cms/faqs}）、Jackson 反序列化（{@code POST/PUT /cms/faq}）及 MyBatis 结果映射。</li>
     *   <li>内部依赖：无（直接写入成员变量 {@code category}）。</li>
     *   <li>下游交互：随实体传入 {@code CmsPortalServiceImpl} → {@code CmsFaqMapper} → {@code doupi_cms_faq.category}。</li>
     *   <li>返回流向：无返回值（{@code void}），状态保存在当前对象中。</li>
     * </ul>
     * </p>
     *
     * @param category 问答分类文案，建议取 {@code 报名}/{@code 费用}/{@code 课程}/{@code 管理}/{@code 住宿}/{@code 心理}，最大长度 32 字符
     */
    public void setCategory(String category) { this.category = category; }

    /**
     * 获取咨询问题标题。
     * <p>
     * 业务逻辑：直接返回当前实体持有的 {@code question} 字段值。<br>
     * 事务/权限/校验：纯 POJO 读取方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；未赋值时返回 {@code null}。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis 参数绑定（{@code selectFaqList} 模糊查询、{@code insertFaq}/{@code updateFaq} 写入）、Jackson 序列化及 Excel 导出反射读取。</li>
     *   <li>内部依赖：无（直接读取成员变量 {@code question}）。</li>
     *   <li>下游交互：关联操作数据库列 {@code doupi_cms_faq.question}。</li>
     *   <li>返回流向：流向 SQL 预编译参数、管理后台列表/详情页或官网 FAQ 展示页。</li>
     * </ul>
     * </p>
     *
     * @return 咨询问题文本（对应 {@code doupi_cms_faq.question}），未赋值时为 {@code null}
     */
    public String getQuestion() { return question; }

    /**
     * 设置咨询问题标题。
     * <p>
     * 业务逻辑：将入参 {@code question} 赋值给当前实体的 {@code question} 字段。<br>
     * 事务/权限/校验：纯 POJO 赋值方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；新增落库时数据库列 {@code question} 为 {@code NOT NULL} 且最长 255 字符，传入 {@code null} 或超长将在持久化层报错。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Spring MVC 查询绑定、Jackson 反序列化（{@code POST/PUT /cms/faq}）以及 MyBatis {@code CmsFaqResult} 结果映射。</li>
     *   <li>内部依赖：无（直接写入成员变量 {@code question}）。</li>
     *   <li>下游交互：随实体传入 {@code CmsPortalServiceImpl} → {@code CmsFaqMapper} → {@code doupi_cms_faq.question}。</li>
     *   <li>返回流向：无返回值（{@code void}）。</li>
     * </ul>
     * </p>
     *
     * @param question 咨询问题内容，落库时非空，最大长度 255 字符；作为列表查询条件时支持关键字模糊搜索
     */
    public void setQuestion(String question) { this.question = question; }

    /**
     * 获取官方规范答复内容。
     * <p>
     * 业务逻辑：直接返回当前实体持有的 {@code answer} 字段值。<br>
     * 事务/权限/校验：纯 POJO 读取方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；未设置时返回 {@code null}。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis 参数绑定（{@code insertFaq}/{@code updateFaq}）与 Jackson 序列化（后台详情与公开 FAQ 列表响应）。</li>
     *   <li>内部依赖：无（直接读取成员变量 {@code answer}）。</li>
     *   <li>下游交互：映射至数据库列 {@code doupi_cms_faq.answer}（{@code TEXT}）。</li>
     *   <li>返回流向：返回至 MyBatis SQL 写入或前端问答展示组件。</li>
     * </ul>
     * </p>
     *
     * @return 官方规范答复正文（对应 {@code doupi_cms_faq.answer}），未赋值时为 {@code null}
     */
    public String getAnswer() { return answer; }

    /**
     * 设置官方规范答复内容。
     * <p>
     * 业务逻辑：将入参 {@code answer} 赋值给当前实体的 {@code answer} 字段。<br>
     * 事务/权限/校验：纯 POJO 赋值方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；新增时数据库列 {@code answer} 为 {@code NOT NULL}，修改时仅当非 {@code null} 才触发更新（允许传入空串清空内容）。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Jackson 请求反序列化（{@code POST/PUT /cms/faq}）及 MyBatis {@code CmsFaqResult} 结果映射。</li>
     *   <li>内部依赖：无（直接写入成员变量 {@code answer}）。</li>
     *   <li>下游交互：随实体传入 {@code CmsPortalServiceImpl} → {@code CmsFaqMapper} → {@code doupi_cms_faq.answer}。</li>
     *   <li>返回流向：无返回值（{@code void}）。</li>
     * </ul>
     * </p>
     *
     * @param answer 官方规范答复文本，落库时不应为 {@code null}
     */
    public void setAnswer(String answer) { this.answer = answer; }

    /**
     * 获取问答展示状态。
     * <p>
     * 业务逻辑：直接返回当前实体持有的 {@code status} 字段值。<br>
     * 事务/权限/校验：纯 POJO 读取方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；未赋值时返回 {@code null}，新增 SQL 会默认兜底为 {@code "0"}。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis 参数绑定（{@code selectFaqList}/{@code insertFaq}/{@code updateFaq}）、Jackson 序列化及 Excel 导出转换。</li>
     *   <li>内部依赖：无（直接读取成员变量 {@code status}）。</li>
     *   <li>下游交互：映射至数据库列 {@code doupi_cms_faq.status} 进行条件筛选或状态更新。</li>
     *   <li>返回流向：流向 SQL 过滤条件、后台状态开关回显及 Excel 字典值转换器。</li>
     * </ul>
     * </p>
     *
     * @return 展示状态编码：{@code "0"}=显示，{@code "1"}=隐藏；未赋值时为 {@code null}
     */
    public String getStatus() { return status; }

    /**
     * 设置问答展示状态。
     * <p>
     * 业务逻辑：将入参 {@code status} 赋值给当前实体的 {@code status} 字段。<br>
     * 事务/权限/校验：纯 POJO 赋值方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；表字段为 {@code CHAR(1)}，仅约定使用 {@code "0"}（显示）或 {@code "1"}（隐藏）。在公开接口中会被显式强制写为 {@code "0"} 以避免前端篡改查询隐藏数据。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code CmsPublicController.getFaqs}（{@code GET /api/public/v1/cms/faqs} 中强制调用 {@code faq.setStatus("0")}）、Spring MVC 参数绑定（{@code GET /cms/faq/list}、{@code POST/PUT /cms/faq}）及 MyBatis 结果映射。</li>
     *   <li>内部依赖：无（直接写入成员变量 {@code status}）。</li>
     *   <li>下游交互：随实体传入 {@code CmsPortalServiceImpl.selectFaqList}/{@code insertFaq}/{@code updateFaq} → {@code CmsFaqMapper} → {@code doupi_cms_faq.status}。</li>
     *   <li>返回流向：无返回值（{@code void}）。</li>
     * </ul>
     * </p>
     *
     * @param status 展示状态编码，合法取值：{@code "0"}（显示）、{@code "1"}（隐藏），查询场景下可为 {@code null}（不限状态）
     */
    public void setStatus(String status) { this.status = status; }

    /**
     * 获取显示排序权重。
     * <p>
     * 业务逻辑：直接返回当前实体持有的 {@code sortOrder} 字段值。<br>
     * 事务/权限/校验：纯 POJO 读取方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；未赋值时返回 {@code null}，新增 SQL 会通过 {@code coalesce(#{sortOrder}, 0)} 默认落库为 {@code 0}。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis 参数绑定（{@code insertFaq}/{@code updateFaq}）与 Jackson JSON 序列化。</li>
     *   <li>内部依赖：无（直接读取成员变量 {@code sortOrder}）。</li>
     *   <li>下游交互：持久化至 {@code doupi_cms_faq.sort_order}，并决定 {@code selectFaqList} 的 {@code ORDER BY sort_order ASC, faq_id DESC} 排序位置。</li>
     *   <li>返回流向：返回至 MyBatis SQL 参数或前端表单/列表展示。</li>
     * </ul>
     * </p>
     *
     * @return 排序权重整数（越小越靠前），未赋值时为 {@code null}
     */
    public Integer getSortOrder() { return sortOrder; }

    /**
     * 设置显示排序权重。
     * <p>
     * 业务逻辑：将入参 {@code sortOrder} 赋值给当前实体的 {@code sortOrder} 字段。<br>
     * 事务/权限/校验：纯 POJO 赋值方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；传入 {@code null} 时新增会采用默认值 {@code 0}，更新时则会跳过该字段保持原值不变。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Jackson 反序列化（{@code POST/PUT /cms/faq}）及 MyBatis {@code CmsFaqResult} 结果映射。</li>
     *   <li>内部依赖：无（直接写入成员变量 {@code sortOrder}）。</li>
     *   <li>下游交互：随实体传入 {@code CmsPortalServiceImpl} → {@code CmsFaqMapper} → {@code doupi_cms_faq.sort_order}。</li>
     *   <li>返回流向：无返回值（{@code void}）。</li>
     * </ul>
     * </p>
     *
     * @param sortOrder 排序权重整数（建议非负整数，数值越小展示越靠前），允许为 {@code null}
     */
    public void setSortOrder(Integer sortOrder) { this.sortOrder = sortOrder; }
}
