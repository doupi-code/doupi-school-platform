package com.doupi.cms.mapper;

import java.util.List;
import com.doupi.cms.domain.CmsFaq;

/**
 * 官网常见问答（FAQ）数据访问接口。
 *
 * <p>所属模块：{@code doupi-cms}（校园官网内容管理模块）
 * <p>所属分层：Mapper（数据访问层接口，由 MyBatis 动态代理生成实现，映射文件位于
 * {@code mapper/cms/CmsFaqMapper.xml}）
 * <p>核心职责：封装官网常见问答表 {@code doupi_cms_faq} 的单条查询、条件列表查询、新增、
 * 选择性更新、单条物理删除及批量物理删除操作。
 * <p>依赖组件与第三方库：
 * <ul>
 *   <li>MyBatis 3（通过 XML 命名空间 {@code com.doupi.cms.mapper.CmsFaqMapper} 绑定 SQL 与 {@code CmsFaqResult} 结果映射）</li>
 *   <li>实体模型：{@link CmsFaq}（承载问答分类、咨询问题、官方答复、显示状态与排序权重）</li>
 *   <li>底层存储：MySQL 业务表 {@code doupi_cms_faq}（InnoDB 引擎，自增主键 {@code faq_id}）</li>
 * </ul>
 * <p>业务定位与适用场景：支撑校园官网“常见问答”栏目的后台运维管理（按分类/关键词维护招生、
 * 费用、课程、管理、住宿、心理等高频问题及官方答复），同时支撑官网公开门户免登录读取已启用
 * （{@code status='0'}）的问答列表向家长与访客展示。
 *
 * <p>【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ul>
 *       <li>{@code com.doupi.cms.service.impl.CmsPortalServiceImpl}（注入为 {@code faqMapper}，对外提供 FAQ 列表、详情、新增、修改与批量删除服务）</li>
 *       <li>间接控制层入口：{@code com.doupi.cms.controller.CmsPortalController}（后台管理接口 {@code /cms/faq/list}、{@code /cms/faq/{faqId}}、{@code /cms/faq}、{@code /cms/faq/{faqIds}}）与 {@code com.doupi.cms.controller.CmsPublicController}（门户公开接口 {@code GET /api/public/v1/cms/faqs}）</li>
 *     </ul>
 *   </li>
 *   <li>下游依赖：
 *     <ul>
 *       <li>MyBatis Mapper XML：{@code doupi-cms/src/main/resources/mapper/cms/CmsFaqMapper.xml}</li>
 *       <li>数据库表：{@code doupi_cms_faq}</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * @author doupi
 */
public interface CmsFaqMapper 
{
    /**
     * 根据问答主键 ID 查询单条常见问答详情。
     *
     * <p>核心逻辑步骤：
     * <ol>
     *   <li>执行 {@code CmsFaqMapper.xml#selectFaqById}，复用 {@code selectFaqVo} 列清单；</li>
     *   <li>按主键条件 {@code faq_id = #{faqId}} 精确检索 {@code doupi_cms_faq} 表；</li>
     *   <li>通过 {@code CmsFaqResult} 将结果行映射为 {@link CmsFaq} 实体对象返回。</li>
     * </ol>
     * <p>事务 / 权限 / 校验标注：Mapper 接口层无 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous}
     * 或 {@code @Validated}/{@code @Valid} 注解；上游 {@code CmsPortalServiceImpl.selectFaqById} 为只读查询无事务声明，
     * 后台接口权限由 {@code CmsPortalController.getFaq} 的 {@code @PreAuthorize("@ss.hasPermi('cms:faq:list')")} 控制。
     * <p>边界与异常场景处理：
     * <ul>
     *   <li>当 {@code faqId} 为 {@code null} 或数据库中无匹配主键时，返回 {@code null}；</li>
     *   <li>若底层数据库连接中断或 SQL 执行失败，向上抛出 Spring 封装的 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code GET /cms/faq/{faqId}}（{@code CmsPortalController.getFaq}） → {@code CmsPortalServiceImpl.selectFaqById} → {@code CmsFaqMapper.selectFaqById}</li>
     *   <li>内部依赖：无 Java 内部方法依赖，直接委托 MyBatis {@code CmsFaqMapper.xml#selectFaqById}</li>
     *   <li>下游交互：只读查询 MySQL 表 {@code doupi_cms_faq}</li>
     *   <li>返回流向：返回 {@link CmsFaq} 实例给 {@code CmsPortalServiceImpl.selectFaqById}，最终由 {@code CmsPortalController.getFaq} 包装为 {@code AjaxResult} 响应给管理后台编辑表单</li>
     * </ul>
     *
     * @param faqId 常见问答主键 ID（对应列 {@code faq_id}，正整数；为 {@code null} 时查询无结果）
     * @return 匹配的 {@link CmsFaq} 实体对象；记录不存在时返回 {@code null}
     */
    public CmsFaq selectFaqById(Long faqId);

    /**
     * 按动态组合条件查询常见问答列表，并按展示优先级排序返回。
     *
     * <p>核心逻辑步骤：
     * <ol>
     *   <li>执行 {@code CmsFaqMapper.xml#selectFaqList}，使用 MyBatis {@code <where>} 动态拼装过滤条件；</li>
     *   <li>若 {@code question} 非空字符串，则拼接模糊检索 {@code question like concat('%', #{question}, '%')}；</li>
     *   <li>若 {@code category} 非空字符串，则按分类精确匹配 {@code category = #{category}}；</li>
     *   <li>若 {@code status} 非空字符串，则按展示状态精确匹配 {@code status = #{status}}（{@code '0'} 显示、{@code '1'} 隐藏）；</li>
     *   <li>最终按 {@code sort_order asc, faq_id desc} 排序（排序值越小越靠前，同权重按最新创建倒序）。</li>
     * </ol>
     * <p>事务 / 权限 / 校验标注：Mapper 接口层无 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous}
     * 或 {@code @Validated}/{@code @Valid} 注解；后台入口由 {@code CmsPortalController.listFaq} 通过
     * {@code @PreAuthorize("@ss.hasPermi('cms:faq:list')")} 鉴权，公开入口 {@code CmsPublicController.getFaqs}
     * 允许免登录访问并在控制器层强制写入 {@code status = "0"} 仅暴露启用状态数据。
     * <p>边界与异常场景处理：
     * <ul>
     *   <li>当入参 {@code faq} 为 {@code null} 或所有筛选字段均为空时，{@code <where>} 不追加条件，返回全表已排序记录；</li>
     *   <li>无匹配数据时返回空集合（非 {@code null}）；</li>
     *   <li>数据库访问异常时由 MyBatis/Spring 抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <br>1）{@code GET /cms/faq/list}（{@code CmsPortalController.listFaq}） → {@code CmsPortalServiceImpl.selectFaqList} → {@code CmsFaqMapper.selectFaqList}；
     *     <br>2）{@code GET /api/public/v1/cms/faqs}（{@code CmsPublicController.getFaqs}，强制 {@code status="0"}） → {@code CmsPortalServiceImpl.selectFaqList} → {@code CmsFaqMapper.selectFaqList}
     *   </li>
     *   <li>内部依赖：直接委托 MyBatis {@code CmsFaqMapper.xml#selectFaqList}</li>
     *   <li>下游交互：只读查询 MySQL 表 {@code doupi_cms_faq}</li>
     *   <li>返回流向：返回 {@code List<CmsFaq>} 给 {@code CmsPortalServiceImpl.selectFaqList}，分别经 {@code CmsPortalController} 包装为 {@code TableDataInfo} 渲染后台列表，或经 {@code CmsPublicController} 包装为 {@code AjaxResult} 供官网前端展示</li>
     * </ul>
     *
     * @param faq 常见问答查询条件实体（可为 {@code null}；有效过滤字段包括 {@code question} 模糊关键词、{@code category} 分类、{@code status} 状态）
     * @return 按 {@code sort_order ASC, faq_id DESC} 排序的 {@link CmsFaq} 列表；无匹配记录时返回空列表
     */
    public List<CmsFaq> selectFaqList(CmsFaq faq);

    /**
     * 新增一条官网常见问答记录并回填数据库自增主键。
     *
     * <p>核心逻辑步骤：
     * <ol>
     *   <li>执行 {@code CmsFaqMapper.xml#insertFaq}，向 {@code doupi_cms_faq} 写入问答记录；</li>
     *   <li>在 SQL 层通过 {@code coalesce} 对可选字段提供缺省值：{@code category} 默认 {@code '报名'}、
     *       {@code status} 默认 {@code '0'}（显示）、{@code sort_order} 默认 {@code 0}；</li>
     *   <li>{@code create_time} 由数据库函数 {@code sysdate()} 自动填充；</li>
     *   <li>配置了 {@code useGeneratedKeys="true" keyProperty="faqId"}，插入完成后自动将自增主键回写至入参 {@code faq.faqId}。</li>
     * </ol>
     * <p>事务 / 权限 / 校验标注：Mapper 接口层无 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous}
     * 或 {@code @Validated}/{@code @Valid} 注解；上游 {@code CmsPortalServiceImpl.insertFaq} 未显式标注 {@code @Transactional}
     * （依赖单条写操作自动提交），权限由 {@code CmsPortalController.addFaq} 的 {@code @PreAuthorize("@ss.hasPermi('cms:faq:add')")} 校验并记录 {@code @Log} 审计日志。
     * <p>边界与异常场景处理：
     * <ul>
     *   <li>表结构中 {@code question}（{@code VARCHAR(255)}）与 {@code answer}（{@code TEXT}）为 {@code NOT NULL}，若为 {@code null} 或超长会抛出 {@code DataIntegrityViolationException}；</li>
     *   <li>入参 {@code faq} 为 {@code null} 时，MyBatis 参数求值或非空约束将触发异常。</li>
     * </ul>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /cms/faq}（{@code CmsPortalController.addFaq}） → {@code CmsPortalServiceImpl.insertFaq} → {@code CmsFaqMapper.insertFaq}</li>
     *   <li>内部依赖：直接委托 MyBatis {@code CmsFaqMapper.xml#insertFaq}</li>
     *   <li>下游交互：向 MySQL 表 {@code doupi_cms_faq} 执行 {@code INSERT} 写入</li>
     *   <li>返回流向：返回受影响行数给 {@code CmsPortalServiceImpl.insertFaq}，由 {@code CmsPortalController.addFaq} 经 {@code toAjax(rows)} 转换为操作成功/失败的 {@code AjaxResult}</li>
     * </ul>
     *
     * @param faq 待新增的常见问答实体（{@code question}、{@code answer} 必填；{@code category}、{@code status}、{@code sortOrder} 为空时 SQL 自动补默认值；成功后 {@code faqId} 会被回填）
     * @return 数据库受影响的行数（正常插入成功返回 {@code 1}）
     */
    public int insertFaq(CmsFaq faq);

    /**
     * 根据主键 ID 选择性更新常见问答记录。
     *
     * <p>核心逻辑步骤：
     * <ol>
     *   <li>执行 {@code CmsFaqMapper.xml#updateFaq}，通过 {@code <set>} 动态拼接待更新字段；</li>
     *   <li>{@code category} 与 {@code question} 仅在非 {@code null} 且非空字符串时更新；{@code answer}、{@code status}、{@code sortOrder} 在非 {@code null} 时更新；</li>
     *   <li>无论业务字段是否变化，均固定刷新 {@code update_time = sysdate()}；</li>
     *   <li>按 {@code where faq_id = #{faqId}} 精准更新目标记录。</li>
     * </ol>
     * <p>事务 / 权限 / 校验标注：Mapper 接口层无 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous}
     * 或 {@code @Validated}/{@code @Valid} 注解；上游 {@code CmsPortalServiceImpl.updateFaq} 未显式标注 {@code @Transactional}，
     * 权限由 {@code CmsPortalController.editFaq} 的 {@code @PreAuthorize("@ss.hasPermi('cms:faq:edit')")} 控制并记录 {@code @Log} 审计日志。
     * <p>边界与异常场景处理：
     * <ul>
     *   <li>当 {@code faq.faqId} 为 {@code null} 或对应记录不存在时，更新不命中任何行并返回 {@code 0}；</li>
     *   <li>并发修改场景下当前 SQL 未携带乐观锁版本号条件，采用后写覆盖策略；</li>
     *   <li>字段超长或数据库异常时抛出 {@code DataIntegrityViolationException} / {@code DataAccessException}。</li>
     * </ul>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code PUT /cms/faq}（{@code CmsPortalController.editFaq}） → {@code CmsPortalServiceImpl.updateFaq} → {@code CmsFaqMapper.updateFaq}</li>
     *   <li>内部依赖：直接委托 MyBatis {@code CmsFaqMapper.xml#updateFaq}</li>
     *   <li>下游交互：对 MySQL 表 {@code doupi_cms_faq} 执行 {@code UPDATE} 操作</li>
     *   <li>返回流向：返回受影响行数给 {@code CmsPortalServiceImpl.updateFaq}，由 {@code CmsPortalController.editFaq} 经 {@code toAjax(rows)} 转换为 {@code AjaxResult}</li>
     * </ul>
     *
     * @param faq 待更新的常见问答实体（{@code faqId} 必填以定位目标行；其余非空字段按动态 SQL 规则覆盖更新）
     * @return 数据库受影响的行数（命中目标行返回 {@code 1}，记录不存在时返回 {@code 0}）
     */
    public int updateFaq(CmsFaq faq);

    /**
     * 根据主键 ID 物理删除单条常见问答记录。
     *
     * <p>核心逻辑步骤：
     * <ol>
     *   <li>执行 {@code CmsFaqMapper.xml#deleteFaqById}；</li>
     *   <li>在 {@code doupi_cms_faq} 表中按 {@code where faq_id = #{faqId}} 执行物理删除。</li>
     * </ol>
     * <p>事务 / 权限 / 校验标注：Mapper 接口层无 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous}
     * 或 {@code @Validated}/{@code @Valid} 注解；若未来在组合写流程中调用，需由调用方 Service 统一管理事务与鉴权。
     * <p>边界与异常场景处理：
     * <ul>
     *   <li>本操作为不可逆物理删除，调用前须确保已完成权限与归属核验；</li>
     *   <li>当 {@code faqId} 为 {@code null} 或对应记录不存在时，删除 0 行并返回 {@code 0}；</li>
     *   <li>数据库异常时向上抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：当前代码库暂无 Service/Controller 直接调用（预留的单条主键删除数据访问方法，现行后台删除入口统一经 {@link #deleteFaqByIds(Long[])} 执行）</li>
     *   <li>内部依赖：直接委托 MyBatis {@code CmsFaqMapper.xml#deleteFaqById}</li>
     *   <li>下游交互：对 MySQL 表 {@code doupi_cms_faq} 执行单条 {@code DELETE} 物理删除</li>
     *   <li>返回流向：返回实际删除行数给直接调用方用于判定删除是否生效</li>
     * </ul>
     *
     * @param faqId 待删除的常见问答主键 ID（对应列 {@code faq_id}）
     * @return 数据库受影响的行数（成功删除返回 {@code 1}，记录不存在返回 {@code 0}）
     */
    public int deleteFaqById(Long faqId);

    /**
     * 根据主键 ID 数组批量物理删除常见问答记录。
     *
     * <p>核心逻辑步骤：
     * <ol>
     *   <li>执行 {@code CmsFaqMapper.xml#deleteFaqByIds}；</li>
     *   <li>通过 MyBatis {@code <foreach collection="array">} 将主键数组展开为 {@code where faq_id in (?, ?, ...)}；</li>
     *   <li>在 {@code doupi_cms_faq} 表中一次性物理删除所有命中的问答记录。</li>
     * </ol>
     * <p>事务 / 权限 / 校验标注：Mapper 接口层无 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous}
     * 或 {@code @Validated}/{@code @Valid} 注解；上游 {@code CmsPortalServiceImpl.deleteFaqByIds} 未显式标注 {@code @Transactional}，
     * 权限由 {@code CmsPortalController.removeFaq} 的 {@code @PreAuthorize("@ss.hasPermi('cms:faq:remove')")} 校验并记录 {@code @Log} 审计日志。
     * <p>边界与异常场景处理：
     * <ul>
     *   <li>调用约束：{@code faqIds} 不可为 {@code null} 或空数组，否则 XML 中的 {@code in ()} 会导致 SQL 语法错误（{@code BadSqlGrammarException}）；上游 {@code CmsPortalServiceImpl.deleteFaqByIds} 已前置判空并直接返回 {@code 0}；</li>
     *   <li>数组中若包含已不存在的 ID，仅删除实际存在的记录并返回真实删除条数；</li>
     *   <li>数组元素过多时受限于 MySQL {@code max_allowed_packet}，管理后台常规批量删除不触发该上限。</li>
     * </ul>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code DELETE /cms/faq/{faqIds}}（{@code CmsPortalController.removeFaq}） → {@code CmsPortalServiceImpl.deleteFaqByIds}（空数组短路保护） → {@code CmsFaqMapper.deleteFaqByIds}</li>
     *   <li>内部依赖：直接委托 MyBatis {@code CmsFaqMapper.xml#deleteFaqByIds}</li>
     *   <li>下游交互：对 MySQL 表 {@code doupi_cms_faq} 执行批量 {@code DELETE ... IN (...)} 物理删除</li>
     *   <li>返回流向：返回实际删除行数给 {@code CmsPortalServiceImpl.deleteFaqByIds}，由 {@code CmsPortalController.removeFaq} 经 {@code toAjax(rows)} 转换为 {@code AjaxResult}</li>
     * </ul>
     *
     * @param faqIds 待批量删除的常见问答主键 ID 数组（须为非空且长度大于 0 的数组）
     * @return 数据库实际删除的记录行数（无任何匹配主键时返回 {@code 0}）
     */
    public int deleteFaqByIds(Long[] faqIds);
}
