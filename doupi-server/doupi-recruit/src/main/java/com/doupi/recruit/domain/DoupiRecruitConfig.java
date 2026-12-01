package com.doupi.recruit.domain;

import com.doupi.common.annotation.Excel;
import com.doupi.common.core.domain.BaseEntity;

/**
 * 招生与系统配置实体对象（映射数据库表 {@code doupi_recruit_config}）
 * <p>
 * 所属分层：Entity/Domain/DTO/VO（数据模型层 / 持久化映射实体）
 * <p>
 * 所属模块：doupi-recruit（招生与访校管理模块）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *     <li>采用 Key-Value 键值对结构存储招生模块的可动态调整配置项，例如招生主管列表（{@code directors_list}）等业务配置。</li>
 *     <li>封装配置主键、配置键、配置值及配置说明，支撑配置读取、幂等保存（存在则更新，不存在则新增）与 Excel 导出。</li>
 * </ul>
 * <p>
 * 核心依赖组件与第三方库：
 * <ul>
 *     <li>{@link BaseEntity}：平台通用实体基类，提供 {@code updateTime} 等基础审计字段；本类显式重定义 {@code remark} 字段并覆写其访问器。</li>
 *     <li>{@link Excel}：平台 POI 表格导出注解，标注配置键、配置值与说明的导出表头。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *     <li>适用于管理后台动态维护招生全局配置参数，以及小程序微信业务处理器按 {@code configKey} 读取 JSON 配置内容。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *     <li>上游调用方：
 *         <ul>
 *             <li>{@code DoupiRecruitConfigController}（{@code GET /recruit/config/{configKey}}、{@code POST /recruit/config/save}）读取配置值返回给前端。</li>
 *             <li>{@code BindingHandler}（{@code binding.listDirectors} 动作）通过 {@code configService.selectConfigByKey("directors_list")} 获取配置并解析主管列表。</li>
 *             <li>{@code IDoupiRecruitConfigService} 及其实现类 {@code DoupiRecruitConfigServiceImpl}（{@code selectConfigByKey}、{@code saveConfig}）。</li>
 *         </ul>
 *     </li>
 *     <li>下游依赖与映射：
 *         <ul>
 *             <li>{@code DoupiRecruitConfigMapper} 接口及 {@code DoupiRecruitConfigMapper.xml}（resultMap {@code DoupiRecruitConfigResult}）。</li>
 *             <li>底层数据库表：{@code doupi_recruit_config}。</li>
 *         </ul>
 *     </li>
 * </ul>
 *
 * @author doupi
 */
public class DoupiRecruitConfig extends BaseEntity
{
    /** Java 序列化版本UID，保障实体序列化与反序列化结构一致性 */
    private static final long serialVersionUID = 1L;

    /**
     * 配置主键ID
     * <p>
     * 对应数据库字段：{@code doupi_recruit_config.config_id}（自增主键，插入时由 MyBatis {@code useGeneratedKeys="true"} 回填）
     */
    private Long configId;

    /**
     * 配置键（唯一业务标识）
     * <p>
     * 对应数据库字段：{@code doupi_recruit_config.config_key}；支持通过 {@link Excel} 导出列“配置键”。
     * <br>业务中既用于精准查询（{@code selectDoupiRecruitConfigByKey}），也作为 {@code updateDoupiRecruitConfig} 与 {@code deleteDoupiRecruitConfigByKey} 的定位条件（例如 {@code directors_list}）。
     */
    @Excel(name = "配置键")
    private String configKey;

    /**
     * 配置值（支持纯文本或 JSON 字符串）
     * <p>
     * 对应数据库字段：{@code doupi_recruit_config.config_value}；支持通过 {@link Excel} 导出列“配置值”。
     * <br>例如当 {@code configKey} 为 {@code directors_list} 时，存储招生主管信息数组的 JSON 字符串。
     */
    @Excel(name = "配置值")
    private String configValue;

    /**
     * 配置项说明备注
     * <p>
     * 对应数据库字段：{@code doupi_recruit_config.remark}；支持通过 {@link Excel} 导出列“说明”。
     * <br>设计说明：因父类 {@link BaseEntity#remark} 未标注 {@link Excel} 注解，此处在子类显式声明同名字段并覆写 getter/setter，以支持配置说明的 Excel 导出与独立映射。
     */
    @Excel(name = "说明")
    private String remark;

    /**
     * 获取配置主键ID
     * <p>
     * 业务与字段说明：读取当前实体持有的 {@code configId} 属性值；无事务、权限或参数校验注解，不抛出异常；新构建且未入库的实体可能返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Jackson JSON 序列化及上层业务读取逻辑。</li>
     *     <li>内部依赖：无（直接返回成员变量 {@code configId}）。</li>
     *     <li>下游交互：对应数据库字段 {@code doupi_recruit_config.config_id}。</li>
     *     <li>返回流向：返回 {@link Long} 类型配置主键给调用方。</li>
     * </ul>
     *
     * @return 配置主键ID，未持久化时可能为 {@code null}
     */
    public Long getConfigId() { return configId; }

    /**
     * 设置配置主键ID
     * <p>
     * 业务与字段说明：写入 {@code configId} 属性值；无事务、权限或参数校验注解，允许传入 {@code null}，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis {@code DoupiRecruitConfigResult} 结果集映射及自增主键回填。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值（{@code void}），更新实体主键状态。</li>
     * </ul>
     *
     * @param configId 配置主键ID
     */
    public void setConfigId(Long configId) { this.configId = configId; }

    /**
     * 获取配置键
     * <p>
     * 业务与字段说明：读取 {@code configKey} 属性值；无事务、权限或参数校验注解，不抛出异常；未赋值时返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitConfigMapper.xml}（列表模糊查询、插入、基于 {@code config_key} 的更新 WHERE 条件）及 Excel 导出。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_config.config_key} 字段。</li>
     *     <li>返回流向：返回配置键字符串给持久化层或展示层。</li>
     * </ul>
     *
     * @return 配置键字符串，未赋值时可能为 {@code null}
     */
    public String getConfigKey() { return configKey; }

    /**
     * 设置配置键
     * <p>
     * 业务与字段说明：写入 {@code configKey} 属性值；无事务、权限或参数校验注解，不抛出异常；在 {@code DoupiRecruitConfigServiceImpl#saveConfig} 新增分支中被赋值为入参 key。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitConfigServiceImpl#saveConfig}、MyBatis 结果映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，用于后续数据库插入或定位更新。</li>
     * </ul>
     *
     * @param configKey 配置键（如 {@code directors_list}）
     */
    public void setConfigKey(String configKey) { this.configKey = configKey; }

    /**
     * 获取配置值
     * <p>
     * 业务与字段说明：读取 {@code configValue} 属性值；无事务、权限或参数校验注解，不抛出异常；若配置为空可能返回 {@code null} 或空串。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitConfigController#getConfig}、{@code BindingHandler#handle}（解析 {@code directors_list} JSON）、{@code DoupiRecruitConfigMapper.xml}（新增/更新绑定）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_config.config_value} 字段。</li>
     *     <li>返回流向：返回配置文本或 JSON 字符串供业务解析或接口直接返回。</li>
     * </ul>
     *
     * @return 配置值字符串，未赋值时可能为 {@code null}
     */
    public String getConfigValue() { return configValue; }

    /**
     * 设置配置值
     * <p>
     * 业务与字段说明：写入 {@code configValue} 属性值；无事务、权限或参数校验注解，不抛出异常；注意在 Mapper XML 更新语句中仅当非 {@code null} 且非空串时才会更新该列。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitConfigServiceImpl#saveConfig}、MyBatis 结果映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，保存在实体中待 Mapper 持久化。</li>
     * </ul>
     *
     * @param configValue 配置值字符串（纯文本或 JSON）
     */
    public void setConfigValue(String configValue) { this.configValue = configValue; }

    /**
     * 获取配置说明备注（覆写 {@link BaseEntity#getRemark()}）
     * <p>
     * 业务与字段说明：读取子类自身持有的 {@code remark} 字段值，避免被父类未标注 {@code @Excel} 的 {@code remark} 隔离；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitConfigMapper.xml}（插入/更新字段绑定）、Excel 导出工具及 Jackson 序列化。</li>
     *     <li>内部依赖：无（直接返回子类成员变量 {@code remark}）。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_config.remark} 字段。</li>
     *     <li>返回流向：返回配置说明文本给调用方或视图响应。</li>
     * </ul>
     *
     * @return 配置说明备注，未设置时可能为 {@code null}
     */
    @Override
    public String getRemark() { return remark; }

    /**
     * 设置配置说明备注（覆写 {@link BaseEntity#setRemark(String)}）
     * <p>
     * 业务与字段说明：写入子类自身的 {@code remark} 字段值，确保与子类 {@code getRemark()} 及 {@code @Excel} 注解读写一致；无事务、权限或参数校验注解，允许传入 {@code null}，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitConfigServiceImpl#saveConfig}、MyBatis {@code DoupiRecruitConfigResult} 映射。</li>
     *     <li>内部依赖：无（直接写入子类成员变量 {@code remark}）。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，供后续持久化落库使用。</li>
     * </ul>
     *
     * @param remark 配置说明文本，允许为 {@code null}
     */
    @Override
    public void setRemark(String remark) { this.remark = remark; }
}
