package com.doupi.cms.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.doupi.cms.domain.CmsConfig;

/**
 * 官网门户参数 Mapper 接口
 *
 * <p><b>所属模块：</b>{@code doupi-cms}（官网门户内容管理模块）
 * <p><b>所属分层：</b>Mapper（MyBatis 数据访问层）
 * <p><b>核心职责：</b>负责官网门户全局键值配置表（{@code doupi_cms_config}）的读取与持久化维护，
 * 支持全量加载、按键查询、单条新增、按键更新以及基于 MySQL 唯一索引的原子级 {@code UPSERT}（不存在则新增、存在则更新）。
 * <p><b>核心依赖：</b>
 * <ul>
 *     <li>数据实体：{@link CmsConfig}（承载参数 ID、唯一键名 {@code configKey}、参数键值 {@code configValue}、中文名称与备注）</li>
 *     <li>MyBatis 注解：{@link Param}（用于在多参数 {@code upsertConfig} 方法中显式绑定 XML 占位符名称）</li>
 *     <li>SQL 映射文件：{@code src/main/resources/mapper/cms/CmsConfigMapper.xml}</li>
 * </ul>
 * <p><b>业务定位与适用场景：</b>管理校园官网的基础站点信息（如站点名称、标语、地址、招生热线、办公时间、ICP 备案号及协议文本等键值配置）；
 * 后台通过本 Mapper 实时落库至 {@code doupi_cms_config}，官网公共门户（{@code PublicCmsMapper}）亦读取同一数据表对外呈现站点配置。
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *     <li>上游调用方：
 *         <ul>
 *             <li>{@code com.doupi.cms.service.impl.CmsPortalServiceImpl}（直接调用 {@link #selectAllConfigs()} 与 {@link #upsertConfig(String, String, String)}）</li>
 *             <li>{@code com.doupi.cms.controller.CmsPortalController}（管理后台 {@code GET /cms/config} 与 {@code PUT /cms/config} 间接触发）</li>
 *         </ul>
 *     </li>
 *     <li>下游依赖：
 *         <ul>
 *             <li>MyBatis XML 映射：{@code mapper/cms/CmsConfigMapper.xml}（namespace 为 {@code com.doupi.cms.mapper.CmsConfigMapper}）</li>
 *             <li>数据库表：{@code doupi_cms_config}（MySQL 门户键值参数表，{@code config_key} 建有唯一约束）</li>
 *         </ul>
 *     </li>
 * </ul>
 *
 * @author doupi
 */
public interface CmsConfigMapper 
{
    /**
     * 按唯一参数键名精确查询单条门户配置记录
     *
     * <p><b>核心逻辑：</b>
     * <ol>
     *     <li>复用 XML 中公共列片段 {@code selectConfigVo}，查询 {@code doupi_cms_config} 的全部列。</li>
     *     <li>以业务唯一键 {@code config_key = #{configKey}} 作为过滤条件，返回对应的单条 {@link CmsConfig} 实体。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b>本方法无事务、权限及参数校验注解；若后续接入业务入口，需由上游 Service/Controller 负责鉴权与参数校验。
     *
     * <p><b>边界与异常说明：</b>
     * <ul>
     *     <li>当 {@code configKey} 为 {@code null}、空串或数据库中无对应配置键时，返回 {@code null}。</li>
     *     <li>若表内唯一索引被破坏导致返回多行，MyBatis {@code selectOne} 将抛出 {@code TooManyResultsException}；数据库故障时抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：当前项目代码中暂无直接调用方（后台配置页当前采用 {@link #selectAllConfigs()} 一次性加载全部键值，本方法预留作单项配置精准查询）</li>
     *     <li>内部依赖：MyBatis 代理绑定 {@code CmsConfigMapper.xml#selectConfigByKey}、{@code selectConfigVo} 与 {@code CmsConfigResult}</li>
     *     <li>下游交互：执行 {@code SELECT} 查询 MySQL 表 {@code doupi_cms_config}</li>
     *     <li>返回流向：返回单条 {@link CmsConfig} 对象给未来调用方读取配置键值</li>
     * </ul>
     *
     * @param configKey 门户配置唯一键名（如 {@code site_name}、{@code hotlines}），对应表列 {@code config_key}
     * @return 匹配的 {@link CmsConfig} 实体；键名不存在时返回 {@code null}
     */
    // 预留按键精查入口：适合后续只需要读取单项站点配置而无需全表加载的场景
    public CmsConfig selectConfigByKey(String configKey);

    /**
     * 查询官网门户参数表中的全部配置记录
     *
     * <p><b>核心逻辑：</b>执行无条件全表查询（复用 {@code selectConfigVo}），
     * 将 {@code doupi_cms_config} 表所有键值配置行映射为 {@link CmsConfig} 列表返回。
     *
     * <p><b>事务 / 权限 / 校验说明：</b>本方法无注解；上游 {@code CmsPortalController.getConfig}
     * 使用 {@code @PreAuthorize("@ss.hasPermi('cms:config:list')")} 校验后台配置查看权限。
     *
     * <p><b>边界与异常说明：</b>
     * <ul>
     *     <li>门户参数表属于低行数配置表，全表读取性能开销可控；当表为空时返回空列表（非 {@code null}）。</li>
     *     <li>数据库连接或 SQL 异常时向上抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code GET /cms/config}（{@code CmsPortalController#getConfig}）
     *         → {@code CmsPortalServiceImpl#getSiteConfig()} → 本方法</li>
     *     <li>内部依赖：MyBatis 代理绑定 {@code CmsConfigMapper.xml#selectAllConfigs}、{@code selectConfigVo} 与 {@code CmsConfigResult}</li>
     *     <li>下游交互：执行全表 {@code SELECT} 读取 MySQL 表 {@code doupi_cms_config}</li>
     *     <li>返回流向：返回 {@code List<CmsConfig>} 至 {@code CmsPortalServiceImpl#getSiteConfig}，遍历组装为 {@code Map<String, Object>}（{@code configKey -> configValue}）后经 {@code AjaxResult} 返回管理后台表单</li>
     * </ul>
     *
     * @return 全部门户参数实体列表；无配置数据时返回空集合
     */
    // 门户配置项总量小且后台表单需一次性渲染全部键值，因此采用全量查询后由 Service 转为键值对 Map
    public List<CmsConfig> selectAllConfigs();

    /**
     * 新增一条官网门户参数记录并回填自增主键
     *
     * <p><b>核心逻辑：</b>
     * <ol>
     *     <li>向 {@code doupi_cms_config} 表插入 {@code config_key}、{@code config_value}、{@code config_name}、{@code remark}，并将 {@code create_time} 设为 {@code sysdate()}。</li>
     *     <li>XML 配置 {@code useGeneratedKeys="true" keyProperty="configId"}，插入成功后自动回填主键到 {@code config.configId}。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b>本方法无事务及校验注解；若后续开放独立新增入口，需在上游补齐权限控制与键名唯一性校验。
     *
     * <p><b>边界与异常说明：</b>
     * <ul>
     *     <li>若 {@code configKey} 与数据库已有键名重复，将触发唯一索引冲突并抛出 {@code DuplicateKeyException}（{@code DataAccessException} 子类）。</li>
     *     <li>{@code config} 为 {@code null} 或违反非空约束时将抛出持久化/数据完整性异常。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：当前项目代码中暂无直接调用方（后台保存配置统一通过 {@link #upsertConfig(String, String, String)} 幂等落库，本方法预留作严格新增场景）</li>
     *     <li>内部依赖：MyBatis 代理绑定 {@code CmsConfigMapper.xml#insertConfig}（启用自增主键回填）</li>
     *     <li>下游交互：执行 {@code INSERT} 写入 MySQL 表 {@code doupi_cms_config}</li>
     *     <li>返回流向：返回受影响行数（{@code 1}）给未来调用方，同时 {@code config.configId} 被回填</li>
     * </ul>
     *
     * @param config 待新增的门户参数实体，需提供唯一 {@code configKey} 及对应配置值
     * @return 数据库受影响行数（插入成功返回 {@code 1}）
     */
    // 预留纯新增入口：需要保留 remark 字段或严格禁止覆盖已有键名时使用
    public int insertConfig(CmsConfig config);

    /**
     * 按配置键名动态更新已有门户参数记录
     *
     * <p><b>核心逻辑：</b>
     * <ol>
     *     <li>通过 XML 中 {@code <set>} 动态拼接非空更新字段：{@code configValue}、{@code configName}、{@code remark}。</li>
     *     <li>强制刷新 {@code update_time = sysdate()}，并以业务唯一键 {@code where config_key = #{configKey}} 定位更新目标行（非按 {@code config_id}）。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b>本方法无注解；若后续由业务层直接调用，需在上游控制事务与权限。
     *
     * <p><b>边界与异常说明：</b>
     * <ul>
     *     <li>当 {@code config.configKey} 为 {@code null} 或数据库中不存在该键名时，不会命中任何记录并返回 {@code 0}。</li>
     *     <li>数据库异常或字段超长时向上抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：当前项目代码中暂无直接调用方（后台配置保存统一使用 {@link #upsertConfig(String, String, String)}，本方法预留作仅允许修改已存在键值的场景）</li>
     *     <li>内部依赖：MyBatis 代理绑定 {@code CmsConfigMapper.xml#updateConfig}</li>
     *     <li>下游交互：执行动态 {@code UPDATE} 更新 MySQL 表 {@code doupi_cms_config}</li>
     *     <li>返回流向：返回受影响行数（{@code 0} 或 {@code 1}）给未来调用方判断更新是否命中</li>
     * </ul>
     *
     * @param config 待更新的门户参数实体，必须提供目标 {@code configKey}，其余非空属性按需覆盖
     * @return 数据库受影响行数（键存在并更新返回 {@code 1}，键不存在返回 {@code 0}）
     */
    // 预留按键更新入口：定位条件采用业务唯一键 config_key 而非自增主键，便于按配置名直接修订
    public int updateConfig(CmsConfig config);

    /**
     * 原子写入或覆盖单条官网门户参数（MySQL UPSERT）
     *
     * <p><b>核心逻辑：</b>
     * <ol>
     *     <li>执行 MySQL 原生 {@code INSERT INTO doupi_cms_config (config_key, config_value, config_name, update_time) VALUES (...) ON DUPLICATE KEY UPDATE ...} 语句。</li>
     *     <li>当 {@code config_key} 尚不存在时插入新配置行；当 {@code config_key} 触发唯一键冲突时，自动就地覆盖 {@code config_value}、{@code config_name} 并刷新 {@code update_time = sysdate()}。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b>本方法无注解；上游 {@code CmsPortalServiceImpl.updateSiteConfig} 声明了 {@code @Transactional}，
     * 确保批量遍历保存多个门户键值对时要么全部落库要么整体回滚；{@code CmsPortalController.updateConfig} 声明了
     * {@code @PreAuthorize("@ss.hasPermi('cms:config:edit')")} 与 {@code @Log} 操作审计注解。
     *
     * <p><b>边界与异常说明：</b>
     * <ul>
     *     <li><b>并发与原子性：</b>依赖 {@code doupi_cms_config.config_key} 上的唯一索引实现数据库级原子“查无则插、有则更”，避免了应用层“先查后插”在并发提交时的竞态冲突。</li>
     *     <li><b>返回值语义差异：</b>在 MySQL 协议下，{@code ON DUPLICATE KEY UPDATE} 新增行返回 {@code 1}，冲突且值发生变更更新返回 {@code 2}，冲突但新旧值完全一致（含时间戳未变时）可能返回 {@code 0}；本 SQL 每次更新均写入 {@code sysdate()}，通常返回 {@code 1} 或 {@code 2}。</li>
     *     <li>上游 {@code CmsPortalServiceImpl#updateSiteConfig} 会将 {@code null} 值兜底转换为空字符串 {@code ""} 再传入，防止写入非法空值；若 {@code configKey} 超长或违反非空约束，将抛出 {@code DataAccessException} 并触发整批事务回滚。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code PUT /cms/config}（{@code CmsPortalController#updateConfig}）
     *         → {@code CmsPortalServiceImpl#updateSiteConfig(Map)}（循环遍历每个配置项）→ 本方法</li>
     *     <li>内部依赖：通过 {@link Param} 显式命名绑定至 {@code CmsConfigMapper.xml#upsertConfig}</li>
     *     <li>下游交互：执行 {@code INSERT ... ON DUPLICATE KEY UPDATE} 写入/更新 MySQL 表 {@code doupi_cms_config}</li>
     *     <li>返回流向：受影响行数返回至 {@code CmsPortalServiceImpl#updateSiteConfig}（调用方不依赖具体返回值计数，全部执行无异常即由 Controller 返回成功提示 {@code AjaxResult}）</li>
     * </ul>
     *
     * @param configKey   参数唯一键名，对应列 {@code config_key}，不可为 {@code null}
     * @param configValue 参数键值文本，对应列 {@code config_value}（上游空值已转为空串 {@code ""}）
     * @param configName  参数显示名称，对应列 {@code config_name}（上游当前默认传入与 {@code configKey} 相同的值）
     * @return MySQL {@code ON DUPLICATE KEY UPDATE} 受影响行数（新插入返回 {@code 1}，冲突更新返回 {@code 2}，未变化返回 {@code 0}）
     */
    // 采用 @Param 显式声明三个独立入参，避免依赖编译期 -parameters 参数名保留开关；利用数据库 ON DUPLICATE KEY UPDATE 消除并发保存竞态
    public int upsertConfig(@Param("configKey") String configKey, 
                            @Param("configValue") String configValue, 
                            @Param("configName") String configName);
}
