package com.doupi.recruit.mapper;

import java.util.List;
import com.doupi.recruit.domain.DoupiRecruitConfig;

/**
 * 招生配置 Mapper 数据访问接口（绑定 XML：{@code DoupiRecruitConfigMapper.xml}）
 * <p>
 * 所属分层：Mapper（持久层 / MyBatis 数据访问映射接口）
 * <p>
 * 所属模块：doupi-recruit（招生与访校管理模块）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *     <li>负责招生键值配置表 {@code doupi_recruit_config} 的数据访问映射，支持按 {@code config_key} 精确读写与删除，以及按配置键模糊检索配置列表。</li>
 *     <li>支撑上层实现招生参数的读取以及“存在则更新、不存在则新增”的幂等式保存（如招生主管列表 {@code directors_list} 等动态配置项）。</li>
 * </ul>
 * <p>
 * 核心依赖组件与第三方库：
 * <ul>
 *     <li>MyBatis 映射引擎：绑定 {@code DoupiRecruitConfigMapper.xml} 中的 SQL 片段与 {@code DoupiRecruitConfigResult} 结果映射。</li>
 *     <li>{@link DoupiRecruitConfig}：招生配置实体对象，封装自增主键 {@code configId}、唯一配置键 {@code configKey}、配置内容 {@code configValue} 及备注 {@code remark}。</li>
 *     <li>{@link List}：JDK 列表集合，用于承载配置列表查询结果。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *     <li>管理后台「招生配置」按配置键加载及保存业务配置参数。</li>
 *     <li>微信小程序业务处理器 {@code BindingHandler} 查询招生主管名单配置（{@code configKey = "directors_list"}）。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *     <li>上游调用方：
 *         <ul>
 *             <li>直接调用方：{@code DoupiRecruitConfigServiceImpl}（{@code IDoupiRecruitConfigService} 实现类）。</li>
 *             <li>间接上游入口：
 *                 <ul>
 *                     <li>{@code DoupiRecruitConfigController}（{@code GET /recruit/config/{configKey}}、{@code POST /recruit/config/save}）。</li>
 *                     <li>{@code BindingHandler}（微信动作 {@code binding.listDirectors}）。</li>
 *                 </ul>
 *             </li>
 *         </ul>
 *     </li>
 *     <li>下游依赖与数据表：
 *         <ul>
 *             <li>XML 映射文件：{@code resources/mapper/recruit/DoupiRecruitConfigMapper.xml}。</li>
 *             <li>底层数据库表：{@code doupi_recruit_config}。</li>
 *         </ul>
 *     </li>
 * </ul>
 *
 * @author doupi
 */
public interface DoupiRecruitConfigMapper 
{
    /**
     * 根据配置键精确查询单条招生配置
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>通过预编译参数 {@code #{configKey}} 精确匹配 {@code doupi_recruit_config.config_key}；</li>
     *     <li>引用 {@code selectDoupiRecruitConfigVo} 读取 {@code config_id}、{@code config_key}、{@code config_value}、{@code remark}、{@code update_time} 并映射为 {@link DoupiRecruitConfig}。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：若 {@code configKey} 为 {@code null}、空串或尚未初始化，SQL 返回空集，方法返回 {@code null}（上层 {@code DoupiRecruitConfigController#getConfig} 据此兜底返回 {@code ""}，{@code saveConfig} 据此分支走新增逻辑）；若表内存在重复 {@code config_key} 将触发 {@code TooManyResultsException}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitConfigController#getConfig}（{@code GET /recruit/config/{configKey}}）、{@code DoupiRecruitConfigController#saveConfig}（{@code POST /recruit/config/save} 保存前判重）、{@code BindingHandler#handle}（{@code binding.listDirectors}）→ {@code DoupiRecruitConfigServiceImpl#selectConfigByKey} / {@code saveConfig}。</li>
     *     <li>内部依赖：{@code DoupiRecruitConfigMapper.xml#selectDoupiRecruitConfigByKey}（引用 {@code selectDoupiRecruitConfigVo} 与 {@code DoupiRecruitConfigResult}）。</li>
     *     <li>下游交互：查询数据库表 {@code doupi_recruit_config}。</li>
     *     <li>返回流向：返回 {@link DoupiRecruitConfig} 至服务层，供前端回显配置值、JSON 解析主管名单或决策执行新增/更新。</li>
     * </ul>
     *
     * @param configKey 唯一配置键名，对应表字段 {@code doupi_recruit_config.config_key}（如 {@code "directors_list"}）
     * @return 匹配的 {@link DoupiRecruitConfig} 实体对象；键不存在时返回 {@code null}
     */
    public DoupiRecruitConfig selectDoupiRecruitConfigByKey(String configKey);

    /**
     * 按条件查询招生配置列表
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>若 {@code config.configKey} 非空则拼接 {@code config_key like concat('%', #{configKey}, '%')} 模糊检索；</li>
     *     <li>返回所有符合条件的配置记录列表。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：当前 {@code DoupiRecruitConfigServiceImpl} 暂未调用本列表查询方法，保留作为标准 Mapper 扩展接口；若直接调用时传入 {@code null} 会引发参数属性访问异常，无匹配记录返回空 {@link List}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：当前暂无活跃上游调用方（{@code DoupiRecruitConfigServiceImpl} 未暴露调用，保留于 Mapper 层）。</li>
     *     <li>内部依赖：{@code DoupiRecruitConfigMapper.xml#selectDoupiRecruitConfigList}（引用 {@code selectDoupiRecruitConfigVo} 与 {@code DoupiRecruitConfigResult}）。</li>
     *     <li>下游交互：查询数据库表 {@code doupi_recruit_config}。</li>
     *     <li>返回流向：返回 {@code List<DoupiRecruitConfig>} 配置实体列表。</li>
     * </ul>
     *
     * @param config 招生配置查询条件实体（不宜为 {@code null}），支持按 {@code configKey} 模糊匹配
     * @return 匹配的 {@link DoupiRecruitConfig} 列表；无记录时返回空集合
     */
    public List<DoupiRecruitConfig> selectDoupiRecruitConfigList(DoupiRecruitConfig config);

    /**
     * 新增招生配置项
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>动态校验 {@code configKey}、{@code configValue}（非空串）与 {@code remark}（非 {@code null}），构造 {@code INSERT INTO doupi_recruit_config} 语句；</li>
     *     <li>启用 {@code useGeneratedKeys="true" keyProperty="configId"} 将自增主键回填至 {@code config.configId}。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}；
     * 上游由 {@code DoupiRecruitConfigController#saveConfig} 校验 {@code recruit:config:edit} 权限并由 {@code DoupiRecruitConfigServiceImpl#saveConfig} 在未查到既有键时触发新增。<br>
     * 边界与异常处理：若 {@code configKey} 或 {@code configValue} 为 {@code null}/空串，动态 XML 会忽略该字段，导致字段全空 SQL 语法错误或数据库非空约束报错；并发首次写入同一 {@code configKey} 时若存在唯一索引将抛出 {@code DuplicateKeyException}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitConfigController#saveConfig}（{@code POST /recruit/config/save}）→ {@code DoupiRecruitConfigServiceImpl#saveConfig(String, String, String)}（当配置键不存在时）。</li>
     *     <li>内部依赖：{@code DoupiRecruitConfigMapper.xml#insertDoupiRecruitConfig}。</li>
     *     <li>下游交互：向数据库表 {@code doupi_recruit_config} 插入配置记录。</li>
     *     <li>返回流向：返回受影响行数 {@code int} 至 {@code saveConfig}，最终经 {@code toAjax} 返回 {@code AjaxResult}。</li>
     * </ul>
     *
     * @param config 待新增的招生配置实体（不可为 {@code null}），必须包含非空的 {@code configKey} 与 {@code configValue}
     * @return 数据库受影响行数（{@code 1} 表示新增成功）
     */
    public int insertDoupiRecruitConfig(DoupiRecruitConfig config);

    /**
     * 按配置键更新招生配置值与备注
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>当 {@code configValue} 非空串、{@code remark} 非 {@code null} 时拼接对应更新列；</li>
     *     <li>自动写入 {@code update_time = sysdate()}；</li>
     *     <li>以 {@code where config_key = #{configKey}} 作为更新定位条件（而非 {@code config_id}）。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}；
     * 上游由 {@code DoupiRecruitConfigController#saveConfig} 校验权限后经 {@code saveConfig} 在配置键已存在时触发更新。<br>
     * 边界与异常处理：注意更新条件使用业务键 {@code config_key}，若 {@code configKey} 为 {@code null} 或库中不存在则返回 {@code 0}；当 {@code configValue} 为空串 {@code ""} 时会被 XML 的 {@code <if test="configValue != null and configValue != ''"> } 跳过而不被清空，仅刷新 {@code remark} 和 {@code update_time}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitConfigController#saveConfig}（{@code POST /recruit/config/save}）→ {@code DoupiRecruitConfigServiceImpl#saveConfig(String, String, String)}（当配置键已存在时）。</li>
     *     <li>内部依赖：{@code DoupiRecruitConfigMapper.xml#updateDoupiRecruitConfig}。</li>
     *     <li>下游交互：更新数据库表 {@code doupi_recruit_config} 中匹配 {@code config_key} 的记录。</li>
     *     <li>返回流向：返回受影响行数 {@code int} 至 {@code saveConfig}，最终通过 {@code toAjax} 返回前端。</li>
     * </ul>
     *
     * @param config 待更新的招生配置实体（不可为 {@code null}），需包含定位键 {@code configKey} 及待修改的 {@code configValue}/{@code remark}
     * @return 数据库受影响行数（{@code 1} 表示更新成功，{@code 0} 表示对应配置键不存在）
     */
    // 注意：XML 的 WHERE 子句按唯一业务键 config_key 定位记录而非自增主键 config_id
    public int updateDoupiRecruitConfig(DoupiRecruitConfig config);

    /**
     * 根据配置键物理删除招生配置项
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>执行 {@code delete from doupi_recruit_config where config_key = #{configKey}} 移除指定配置。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：若 {@code configKey} 为 {@code null} 或不存在对应记录，返回 {@code 0}；当前 {@code DoupiRecruitConfigServiceImpl} 未调用该方法，保留于 Mapper 层供后续扩展。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：当前暂无活跃上游调用方（{@code DoupiRecruitConfigServiceImpl} 未暴露调用，保留于 Mapper 层）。</li>
     *     <li>内部依赖：{@code DoupiRecruitConfigMapper.xml#deleteDoupiRecruitConfigByKey}。</li>
     *     <li>下游交互：删除数据库表 {@code doupi_recruit_config} 中指定 {@code config_key} 行。</li>
     *     <li>返回流向：返回受影响行数 {@code int}。</li>
     * </ul>
     *
     * @param configKey 待删除的配置键名，对应表字段 {@code doupi_recruit_config.config_key}
     * @return 数据库受影响行数（{@code 1} 表示删除成功，{@code 0} 表示键不存在）
     */
    public int deleteDoupiRecruitConfigByKey(String configKey);
}
