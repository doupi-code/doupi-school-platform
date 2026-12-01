package com.doupi.cms.domain;

import com.doupi.common.core.domain.BaseEntity;

/**
 * 官网门户基础参数实体类，对应数据库表 {@code doupi_cms_config}。
 *
 * <p><b>所属分层</b>：Entity/Domain/DTO/VO（持久化领域实体类）</p>
 * <p><b>所属模块</b>：{@code doupi-cms} 官网内容管理独立模块</p>
 * <p><b>核心职责与功能定位</b>：
 * 以键值对（Key-Value）结构映射学校官网的全局门户基础配置项，包括站点中英文名称、办学标语、
 * 副标题、校区地址、咨询热线、接待时间、ICP 备案号以及核心办学成效/校园硬件统计指标等；
 * 支持单条参数查询、全量配置拉取汇总为站点配置 Map 以及按 {@code configKey} 新增/更新。
 * </p>
 * <p><b>核心依赖组件</b>：
 * <ul>
 *     <li>{@link BaseEntity}：继承 {@code Serializable} 序列化接口与 {@code createTime}/{@code updateTime} 等公共基类属性；</li>
 *     <li>MyBatis {@code CmsConfigMapper.xml}：通过 {@code CmsConfigResult} 完成表字段与实体属性映射；</li>
 *     <li>Spring MVC / Jackson：在需要直接返回或接收参数实体时完成 JSON 序列化/反序列化。</li>
 * </ul>
 * </p>
 * <p><b>业务定位与适用场景</b>：
 * 适用于管理后台“官网CMS → 门户参数”页面的全量站点参数读取与保存同步。
 * 本类在加载全量参数时由 {@code CmsPortalServiceImpl.getSiteConfig()} 遍历转换为前端易消费的 {@code Map<String, Object>} 键值字典。
 * </p>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *     <li><b>上游调用方</b>：
 *         <ul>
 *             <li>{@code com.doupi.cms.controller.CmsPortalController}：
 *                 {@code GET /cms/config} → {@code ICmsPortalService.getSiteConfig()}（内部遍历 {@code List<CmsConfig>} 提取键值）；</li>
 *             <li>{@code com.doupi.cms.service.impl.CmsPortalServiceImpl}：调用 {@code CmsConfigMapper.selectAllConfigs()} 获取本实体列表；</li>
 *             <li>{@code com.doupi.cms.mapper.CmsConfigMapper}：声明 {@code selectConfigByKey}、{@code selectAllConfigs}、
 *                 {@code insertConfig}、{@code updateConfig} 等以本类为入参或出参的持久化方法。</li>
 *         </ul>
 *     </li>
 *     <li><b>下游依赖与持久化映射</b>：
 *         <ul>
 *             <li>{@code doupi-cms/src/main/resources/mapper/cms/CmsConfigMapper.xml}（{@code resultMap="CmsConfigResult"}）；</li>
 *             <li>MySQL 数据表 {@code doupi_cms_config}（主键 {@code config_id}，唯一索引 {@code uk_config_key(config_key)}）；</li>
 *             <li>协同访问：管理端 {@code PUT /cms/config} 通过 {@code CmsConfigMapper.upsertConfig} 直接写入同表；
 *                 公开端 {@code GET /api/public/v1/cms/site} 与 {@code GET /api/v1/public/site} 经 {@code PublicCmsService.site()} →
 *                 {@code PublicCmsMapper.config()} 以 {@code Map} 形式读取同表白名单配置项。</li>
 *         </ul>
 *     </li>
 * </ul>
 *
 * @author doupi
 */
public class CmsConfig extends BaseEntity
{
    // 显式固定序列化版本号，确保实体序列化在版本迭代时保持兼容
    private static final long serialVersionUID = 1L;

    /**
     * 参数主键 ID。
     * <p>对应数据库列：{@code doupi_cms_config.config_id}（{@code BIGINT NOT NULL AUTO_INCREMENT}，主键）。</p>
     * <p>说明：执行 {@code CmsConfigMapper.insertConfig} 时通过 {@code useGeneratedKeys="true" keyProperty="configId"} 自动回填。</p>
     */
    private Long configId;

    /**
     * 参数唯一键名。
     * <p>对应数据库列：{@code doupi_cms_config.config_key}（{@code VARCHAR(64) NOT NULL}，唯一索引 {@code uk_config_key}）。</p>
     * <p>常见预置/公开白名单键名示例：
     * {@code site_name}（站点名称）、{@code site_name_en}（英文名称）、{@code slogan}（办学主标语）、
     * {@code subtitle}（副标题）、{@code kicker}（英文前导标语）、{@code address}（校区地址）、
     * {@code hotlines}（官方咨询热线 JSON 数组）、{@code admissions_line}（招生专线）、
     * {@code office_hours}（接待时间）、{@code icp}（ICP 备案号）、{@code stat_results}（办学战报 JSON）、
     * {@code stat_campus}（校园硬件指标 JSON）、{@code privacy_policy}、{@code privacy_version}、{@code user_agreement}。</p>
     * <p>说明：在 {@code CmsConfigMapper.updateConfig} 中作为 {@code where config_key = #{configKey}} 的唯一更新定位键。</p>
     */
    private String configKey;

    /**
     * 参数键值内容。
     * <p>对应数据库列：{@code doupi_cms_config.config_value}（{@code TEXT NOT NULL}）。</p>
     * <p>说明：可存放纯文本（如站点名、地址、备案号）或 JSON 字符串（如热线数组、数据看板指标列表）。</p>
     */
    private String configValue;

    /**
     * 参数中文显示名称。
     * <p>对应数据库列：{@code doupi_cms_config.config_name}（{@code VARCHAR(128) NOT NULL}）。</p>
     * <p>说明：用于在管理后台或数据库维护时辨识配置项的业务含义（如「学校站点名称」「官网ICP备案号」）。</p>
     */
    private String configName;

    /**
     * 参数备注说明。
     * <p>对应数据库列：{@code doupi_cms_config.remark}（{@code VARCHAR(255) DEFAULT ''}）。</p>
     * <p>说明：本类单独声明 {@code remark} 字段并覆写父类 {@link BaseEntity} 的访问器，用于直接承载配置项的使用位置或维护说明。</p>
     */
    // 本类独立持有 remark 字段并覆写父类 getter/setter，使 MyBatis 与本类访问保持直接字段映射
    private String remark;

    /**
     * 获取参数主键 ID。
     *
     * <p><b>业务逻辑</b>：返回当前门户配置记录的主键 {@code configId}。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解（纯实体属性访问器）。</p>
     * <p><b>入参</b>：无。</p>
     * <p><b>异常与边界</b>：不抛出异常；新建未落库时返回 {@code null}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis 插入回填后的业务读取或 JSON 序列化器；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_config.config_id}；</li>
     *     <li><b>返回流向</b>：返回给调用方标识配置记录。</li>
     * </ul>
     *
     * @return 参数主键 ID，未落库或未赋值时为 {@code null}
     */
    public Long getConfigId()
    {
        return configId;
    }

    /**
     * 设置参数主键 ID。
     *
     * <p><b>业务逻辑</b>：将数据库主键值写入当前实体的 {@code configId} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；新增场景可传入 {@code null}，由数据库自增生成并回填。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis 结果集封装（{@code selectAllConfigs}/{@code selectConfigByKey}）及 {@code insertConfig} 主键回填；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_config.config_id}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param configId 参数主键 ID，正整数，新增前可为 {@code null}
     */
    public void setConfigId(Long configId)
    {
        this.configId = configId;
    }

    /**
     * 获取参数唯一键名。
     *
     * <p><b>业务逻辑</b>：返回配置项的英文唯一标识键名。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；若返回 {@code null} 且用于 {@code Map.put}，将以 {@code null} 为键写入 Map。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：{@code CmsPortalController.getConfig}（{@code GET /cms/config}）→
     *         {@code CmsPortalServiceImpl.getSiteConfig()}（作为返回 {@code Map} 的 Key），以及 MyBatis {@code insertConfig}/{@code updateConfig}；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_config.config_key}（唯一索引 {@code uk_config_key}）；</li>
     *     <li><b>返回流向</b>：作为站点配置响应 Map 的属性键输出给管理后台前端，或作为更新条件定位数据行。</li>
     * </ul>
     *
     * @return 参数唯一键名字符串，未设置时为 {@code null}
     */
    public String getConfigKey()
    {
        return configKey;
    }

    /**
     * 设置参数唯一键名。
     *
     * <p><b>业务逻辑</b>：将参数唯一键名写入 {@code configKey} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；执行 {@code insertConfig} 时若键名重复，数据库唯一索引 {@code uk_config_key} 将触发唯一键冲突异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis {@code selectAllConfigs}/{@code selectConfigByKey} 结果集映射及业务构造赋值；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_config.config_key}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param configKey 参数键名，数据库非空且全局唯一，最大长度 64 字符
     */
    public void setConfigKey(String configKey)
    {
        this.configKey = configKey;
    }

    /**
     * 获取参数键值内容。
     *
     * <p><b>业务逻辑</b>：返回配置项对应的实际值字符串（纯文本或 JSON 序列化字符串）。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；未赋值时返回 {@code null}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：{@code CmsPortalController.getConfig}（{@code GET /cms/config}）→
     *         {@code CmsPortalServiceImpl.getSiteConfig()}（作为返回 {@code Map} 的 Value），以及 MyBatis {@code insertConfig}/{@code updateConfig}；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_config.config_value}（{@code TEXT}）；</li>
     *     <li><b>返回流向</b>：作为站点配置响应 Map 的值返回给管理端门户配置页面渲染。</li>
     * </ul>
     *
     * @return 参数键值字符串，未设置时为 {@code null}
     */
    public String getConfigValue()
    {
        return configValue;
    }

    /**
     * 设置参数键值内容。
     *
     * <p><b>业务逻辑</b>：将配置项值写入 {@code configValue} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；更新时传入 {@code null} 会被动态 SQL 跳过，新增时不可为 {@code null}（表列 {@code NOT NULL}）。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis {@code selectAllConfigs}/{@code selectConfigByKey} 结果集映射及业务构造赋值；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_config.config_value}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param configValue 参数键值（纯文本或 JSON 字符串），数据库非空
     */
    public void setConfigValue(String configValue)
    {
        this.configValue = configValue;
    }

    /**
     * 获取参数中文显示名称。
     *
     * <p><b>业务逻辑</b>：返回配置项的中文说明名称。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；未设置时返回 {@code null}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis {@code insertConfig}/{@code updateConfig} 参数绑定与对象序列化；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_config.config_name}；</li>
     *     <li><b>返回流向</b>：流向数据库写入语句或上层展示对象。</li>
     * </ul>
     *
     * @return 参数中文名称，未赋值时为 {@code null}
     */
    public String getConfigName()
    {
        return configName;
    }

    /**
     * 设置参数中文显示名称。
     *
     * <p><b>业务逻辑</b>：将配置项的中文名称赋值给 {@code configName} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；更新时为 {@code null} 则跳过该列更新，新增时受表约束不可为 {@code null}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis 结果集映射（{@code selectAllConfigs}/{@code selectConfigByKey}）及业务赋值；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_config.config_name}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param configName 参数中文名称，数据库非空且最大长度 128 字符
     */
    public void setConfigName(String configName)
    {
        this.configName = configName;
    }

    /**
     * 获取参数备注说明。
     *
     * <p><b>业务逻辑</b>：覆写 {@link BaseEntity#getRemark()}，返回本类独立维护的 {@code remark} 字段值。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>入参</b>：无。</p>
     * <p><b>异常与边界</b>：不抛出异常；未填写备注时返回 {@code null} 或空串。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis {@code insertConfig}/{@code updateConfig} 参数读取及 JSON 序列化器；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_config.remark}；</li>
     *     <li><b>返回流向</b>：流向持久化写入或展示输出。</li>
     * </ul>
     *
     * @return 参数备注说明字符串，未设置时为 {@code null}
     */
    public String getRemark()
    {
        return remark;
    }

    /**
     * 设置参数备注说明。
     *
     * <p><b>业务逻辑</b>：覆写 {@link BaseEntity#setRemark(String)}，将备注文本写入本类的 {@code remark} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；更新时传入 {@code null} 会跳过该列更新，保持原备注不变。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis {@code CmsConfigResult} 结果集映射及业务构造赋值；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_config.remark}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param remark 备注说明字符串，数据库最大长度 255 字符，可为 {@code null}
     */
    public void setRemark(String remark)
    {
        this.remark = remark;
    }
}
