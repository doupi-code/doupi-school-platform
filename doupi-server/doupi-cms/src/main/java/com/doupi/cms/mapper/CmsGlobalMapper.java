package com.doupi.cms.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.doupi.cms.domain.CmsGlobal;

/**
 * 官网全局布局与公共组件配置数据访问接口。
 *
 * <p>所属模块：{@code doupi-cms}（校园官网可视化搭建与内容管理模块）
 * <p>所属分层：Mapper（数据访问层接口，由 MyBatis 动态代理生成实现，映射文件位于
 * {@code mapper/cms/CmsGlobalMapper.xml}）
 * <p>核心职责：封装官网全局配置表 {@code doupi_cms_global} 的按类别单条读取、全量读取以及基于唯一键
 * {@code uk_category(category)} 的原子新增或更新（Upsert）操作。
 * <p>依赖组件与第三方库：
 * <ul>
 *   <li>MyBatis 3（通过 {@link Param} 绑定具名参数，并在 {@code CmsGlobalMapper.xml} 中映射 {@code CmsGlobalResult}）</li>
 *   <li>实体模型：{@link CmsGlobal}（承载布局类别 {@code category}、结构化 JSON 配置 {@code configContent} 及备注 {@code remark}）</li>
 *   <li>底层存储：MySQL 业务表 {@code doupi_cms_global}（InnoDB 引擎，{@code category} 建有唯一索引 {@code uk_category}，{@code config_content} 为 {@code JSON NOT NULL} 列）</li>
 * </ul>
 * <p>业务定位与适用场景：用于管理官网跨页面复用的全局布局与公共组件配置（如顶部导航 {@code header}、
 * 页脚版权与备案 {@code footer}、全站 SEO 信息 {@code seo}、悬浮咨询栏 {@code floating} 等）。
 * 上游服务层结合 Redis 缓存（键前缀 {@code cms:global:}）加速读取，并在保存变更时同步驱逐全局及页面渲染缓存。
 *
 * <p>【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ul>
 *       <li>{@code com.doupi.cms.service.impl.CmsPageBuilderServiceImpl}（注入为 {@code globalMapper}，在 {@code getGlobal}、{@code getAllGlobals}、{@code saveGlobal} 中直接调用，并由 {@code renderPage} 经 {@code getGlobal} 间接触发）</li>
 *       <li>间接控制层入口：{@code com.doupi.cms.controller.CmsPageBuilderController}（后台全局布局管理接口 {@code GET /cms/builder/global/{category}} 与 {@code PUT /cms/builder/global}）</li>
 *     </ul>
 *   </li>
 *   <li>下游依赖：
 *     <ul>
 *       <li>MyBatis Mapper XML：{@code doupi-cms/src/main/resources/mapper/cms/CmsGlobalMapper.xml}</li>
 *       <li>数据库表：{@code doupi_cms_global}（涉及 JSON 字段 {@code config_content} 的读写）</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * @author doupi
 */
public interface CmsGlobalMapper
{
    /**
     * 按全局布局类别精确查询单条全局配置记录。
     *
     * <p>核心逻辑步骤：
     * <ol>
     *   <li>执行 {@code CmsGlobalMapper.xml#selectGlobalByCategory}，复用 {@code selectGlobalVo} 列清单；</li>
     *   <li>利用唯一索引 {@code uk_category} 按 {@code where category = #{category} limit 1} 检索单条记录；</li>
     *   <li>通过 {@code CmsGlobalResult} 将 {@code config_content} 等字段映射为 {@link CmsGlobal} 实体返回。</li>
     * </ol>
     * <p>事务 / 权限 / 校验标注：Mapper 接口层无 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous}
     * 或 {@code @Validated}/{@code @Valid} 注解；上游 {@code CmsPageBuilderServiceImpl.getGlobal} 为缓存回源只读方法
     * 无事务声明，后台管理入口权限由 {@code CmsPageBuilderController.getGlobal} 的
     * {@code @PreAuthorize("@ss.hasPermi('cms:config:list')")} 校验。
     * <p>边界与异常场景处理：
     * <ul>
     *   <li>当 {@code category} 为 {@code null}、空串或数据库中尚未初始化该类别配置时，返回 {@code null}（上游 Service 仅对非 {@code null} 结果写入 30 分钟 Redis 缓存，避免缓存空对象）；</li>
     *   <li>数据库访问异常时向上抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <br>1）{@code GET /cms/builder/global/{category}}（{@code CmsPageBuilderController.getGlobal}） → {@code CmsPageBuilderServiceImpl.getGlobal}（Redis 未命中回源） → {@code CmsGlobalMapper.selectGlobalByCategory}；
     *     <br>2）{@code CmsPageBuilderServiceImpl.renderPage}（组装 {@code header}/{@code footer} 全局配置） → {@code CmsPageBuilderServiceImpl.getGlobal} → {@code CmsGlobalMapper.selectGlobalByCategory}
     *   </li>
     *   <li>内部依赖：直接委托 MyBatis {@code CmsGlobalMapper.xml#selectGlobalByCategory}</li>
     *   <li>下游交互：只读查询 MySQL 表 {@code doupi_cms_global}（读取 {@code config_content} 等列）</li>
     *   <li>返回流向：返回 {@link CmsGlobal} 给 {@code CmsPageBuilderServiceImpl.getGlobal} 回填 Redis 缓存 {@code cms:global:{category}}，再返回给 {@code CmsPageBuilderController.getGlobal} 包装为 {@code AjaxResult} 或用于 {@code renderPage} 聚合渲染结果</li>
     * </ul>
     *
     * @param category 布局类别标识（对应列 {@code category}，如 {@code header}、{@code footer}、{@code seo}、{@code floating}；通过 {@code @Param("category")} 绑定）
     * @return 对应类别的 {@link CmsGlobal} 配置实体；不存在时返回 {@code null}
     */
    CmsGlobal selectGlobalByCategory(@Param("category") String category);

    /**
     * 查询官网所有已落库的全局布局与公共组件配置列表。
     *
     * <p>核心逻辑步骤：
     * <ol>
     *   <li>执行 {@code CmsGlobalMapper.xml#selectAllGlobals}，无过滤条件检索 {@code doupi_cms_global} 全部行；</li>
     *   <li>通过 {@code CmsGlobalResult} 逐行映射为 {@link CmsGlobal} 列表返回。</li>
     * </ol>
     * <p>事务 / 权限 / 校验标注：Mapper 接口层无 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous}
     * 或 {@code @Validated}/{@code @Valid} 注解；上游 {@code CmsPageBuilderServiceImpl.getAllGlobals} 为只读直查，无事务声明。
     * <p>边界与异常场景处理：
     * <ul>
     *   <li>该表按类别唯一存储，全表数据量极小（通常仅数条记录），全量查询无性能隐患；</li>
     *   <li>表内无任何数据时返回空集合（非 {@code null}）；</li>
     *   <li>数据库异常时向上抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code CmsPageBuilderServiceImpl.getAllGlobals} → {@code CmsGlobalMapper.selectAllGlobals}（当前 Controller 层未直接暴露全量读取接口，保留供服务层批量读取全局配置使用）</li>
     *   <li>内部依赖：直接委托 MyBatis {@code CmsGlobalMapper.xml#selectAllGlobals}</li>
     *   <li>下游交互：只读全表查询 MySQL 表 {@code doupi_cms_global}</li>
     *   <li>返回流向：返回 {@code List<CmsGlobal>} 给 {@code CmsPageBuilderServiceImpl.getAllGlobals}，供调用方按类别遍历或聚合展示</li>
     * </ul>
     *
     * @return 全量 {@link CmsGlobal} 配置列表；表为空时返回空列表
     */
    List<CmsGlobal> selectAllGlobals();

    /**
     * 新增或按唯一类别覆盖更新全局布局配置（MySQL {@code ON DUPLICATE KEY UPDATE} 原子 Upsert）。
     *
     * <p>核心逻辑步骤：
     * <ol>
     *   <li>执行 {@code CmsGlobalMapper.xml#upsertGlobal}，尝试向 {@code doupi_cms_global} 插入 {@code category}、{@code config_content}、{@code remark} 与 {@code update_time = sysdate()}；</li>
     *   <li>当 {@code category} 命中表唯一索引 {@code uk_category} 冲突时，自动转为就地更新 {@code config_content}、{@code remark} 并刷新 {@code update_time = sysdate()}；</li>
     *   <li>配置了 {@code useGeneratedKeys="true" keyProperty="id"}，写入或更新后将对应主键回填至入参 {@code global.id}。</li>
     * </ol>
     * <p>事务 / 权限 / 校验标注：Mapper 接口层无 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous}
     * 或 {@code @Validated}/{@code @Valid} 注解；上游 {@code CmsPageBuilderServiceImpl.saveGlobal} 未标注 {@code @Transactional}
     * （单条原子 Upsert 落库成功后主动清理 Redis 全局及页面渲染缓存），后台接口权限由
     * {@code CmsPageBuilderController.saveGlobal} 的 {@code @PreAuthorize("@ss.hasPermi('cms:config:edit')")} 校验并记录 {@code @Log} 审计日志。
     * <p>边界与异常场景处理：
     * <ul>
     *   <li>返回值语义：依据 MySQL {@code ON DUPLICATE KEY UPDATE} 规则，首次插入返回 {@code 1}，唯一键冲突触发更新通常返回 {@code 2}（若同秒内所有字段值与原值完全一致可能返回 {@code 0}），上游以 {@code row > 0} 判定写入生效；</li>
     *   <li>字段约束：{@code category}（{@code VARCHAR(50)}）与 {@code config_content}（{@code JSON}）均为 {@code NOT NULL}，若为 {@code null} 或 {@code configContent} 不是合法 JSON 文本，MySQL 将拒绝写入并抛出 {@code DataIntegrityViolationException} / {@code UncategorizedSQLException}；</li>
     *   <li>并发控制：依赖数据库唯一索引行锁保证同一 {@code category} 并发写入的原子性，不会产生重复类别记录。</li>
     * </ul>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code PUT /cms/builder/global}（{@code CmsPageBuilderController.saveGlobal}） → {@code CmsPageBuilderServiceImpl.saveGlobal}（写库后驱逐 Redis 缓存） → {@code CmsGlobalMapper.upsertGlobal}</li>
     *   <li>内部依赖：直接委托 MyBatis {@code CmsGlobalMapper.xml#upsertGlobal}</li>
     *   <li>下游交互：对 MySQL 表 {@code doupi_cms_global} 执行 {@code INSERT ... ON DUPLICATE KEY UPDATE} 写入（操作 {@code config_content} 等列）</li>
     *   <li>返回流向：返回受影响行数给 {@code CmsPageBuilderServiceImpl.saveGlobal}（当 {@code row > 0} 时触发清理 {@code cms:global:{category}} 与全部 {@code cms:page:render:} 渲染缓存），最终经 {@code CmsPageBuilderController.saveGlobal} 转为 {@code AjaxResult}</li>
     * </ul>
     *
     * @param global 全局配置实体（{@code category} 与合法 JSON 字符串格式的 {@code configContent} 必填；{@code remark} 可选；执行后主键回填至 {@code id}）
     * @return 受影响行数（新增返回 {@code 1}，冲突更新返回 {@code 2}，内容及时间戳无任何变化时可能返回 {@code 0}）
     */
    int upsertGlobal(CmsGlobal global);
}
