package com.doupi.edu.mapper;

import java.util.List;
import java.util.Map;
import com.doupi.edu.domain.EduCelebration;

/**
 * 提分喜报（提分光荣榜）Mapper 数据访问接口（映射数据库表 {@code edu_celebration}）。
 *
 * <p><b>所属模块：</b>{@code doupi-edu}（教务管理模块）</p>
 * <p><b>所属分层：</b>Mapper（数据访问层 / DAO 接口）</p>
 *
 * <p><b>核心职责与整体功能定位：</b><br>
 * 定义学生提分喜报与高考/调考提分光荣榜的持久化操作契约，具体 SQL 由同名 XML 映射文件
 * {@code mapper/edu/EduCelebrationMapper.xml} 实现，涵盖单条及分页条件查询、单条新增（自增主键回填）、
 * 动态更新、单条及批量物理删除、全表截断清空以及面向管理看板/荣誉大屏的批次聚合与分段统计查询。</p>
 *
 * <p><b>依赖的核心组件 / 工具 / 第三方库：</b></p>
 * <ul>
 *   <li>MyBatis 持久化框架：通过动态代理将接口方法绑定到 {@code EduCelebrationMapper.xml} 中的同名 SQL 语句，完成参数绑定（{@code #{...}}）与 {@code EduCelebrationResult} / {@code java.util.Map} 结果集映射。</li>
 *   <li>领域实体 {@link EduCelebration}：承载学生真实姓名、脱敏姓名、选科、原始分、现考分、提分值、届别批次、荣誉标签、状态及排序权重等持久化字段。</li>
 *   <li>JDK 集合类型 {@link List}、{@link Map}：承载列表结果集与大屏聚合统计结果。</li>
 * </ul>
 *
 * <p><b>业务定位与适用场景：</b><br>
 * 支撑后台教务人员对提分光荣榜名单的日常维护、Excel 批量导入入库、导出与数据重置，
 * 同时为校园无登录态大屏及后台顶部统计卡提供按考试届别批次分组与高分段分布的实时聚合查询。</p>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code com.doupi.edu.service.impl.EduCelebrationServiceImpl}：注入本接口并直接调用全部 9 个数据访问方法（其中 {@code importCelebration}、{@code insertEduCelebration}、{@code updateEduCelebration} 均在写库前补充姓名脱敏、提分计算与标签推导）。</li>
 *       <li>Web 控制层入口（经由 {@code IEduCelebrationService} 间接触发）：
 *           {@code com.doupi.web.controller.edu.EduCelebrationController}（{@code /edu/celebration/**} 管理接口）与
 *           {@code com.doupi.web.controller.screen.DoupiScreenController}（{@code /screen/celebration/**} 大屏接口）。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖关系：</b>
 *     <ul>
 *       <li>MyBatis XML 映射：{@code doupi-edu/src/main/resources/mapper/edu/EduCelebrationMapper.xml}（namespace 为 {@code com.doupi.edu.mapper.EduCelebrationMapper}）。</li>
 *       <li>持久化实体：{@link com.doupi.edu.domain.EduCelebration}。</li>
 *       <li>数据库表：MySQL 表 {@code edu_celebration}（物理增删改查、批次分组聚合及 {@code truncate table}）。</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * @author doupi
 */
public interface EduCelebrationMapper 
{
    /**
     * 根据主键 ID 精确查询单条提分喜报记录。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>复用 XML 片段 {@code selectEduCelebrationVo} 查询 {@code edu_celebration} 全量业务与审计字段。</li>
     *   <li>按主键 {@code celebration_id = #{celebrationId}} 过滤，通过 {@code EduCelebrationResult} 映射为实体对象。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b><br>
     * 本 Mapper 方法无 {@code @Transactional}、权限及参数校验注解（纯只读查询）；接口鉴权由上游 {@code EduCelebrationController#getInfo} 的 {@code @PreAuthorize} 控制。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>当 {@code celebrationId} 为 {@code null} 或数据库中无匹配记录时，MyBatis 返回 {@code null}，不抛出异常。</li>
     *   <li>若数据库连接或 SQL 执行异常，由 MyBatis/Spring 封装为 {@code DataAccessException} 向上抛出并交由全局异常处理器捕获。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/celebration/{celebrationId}}（{@code EduCelebrationController#getInfo}）→ {@code EduCelebrationServiceImpl#selectEduCelebrationById} → 本方法。</li>
     *   <li>内部依赖：关联 XML 语句 {@code selectEduCelebrationById}、公共 SQL 片段 {@code selectEduCelebrationVo} 及结果映射 {@code EduCelebrationResult}。</li>
     *   <li>下游交互：只读查询 MySQL 表 {@code edu_celebration}。</li>
     *   <li>返回流向：返回 {@link EduCelebration} 给 Service 层并透传至 Controller，最终序列化为 JSON 供编辑弹窗回显。</li>
     * </ul>
     *
     * @param celebrationId 提分喜报主键 ID（对应 {@code edu_celebration.celebration_id}），建议为非空正整数
     * @return 匹配的 {@link EduCelebration} 实体对象；记录不存在或入参为 {@code null} 时返回 {@code null}
     */
    public EduCelebration selectEduCelebrationById(Long celebrationId);

    /**
     * 按动态条件查询提分喜报列表（支持姓名/脱敏名、选科、批次、状态及荣誉标签筛选）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>展开 {@code selectEduCelebrationVo} 基础列清单，按入参实体各非空字段动态拼接 {@code WHERE} 条件：
     *       {@code studentName} 同时模糊匹配 {@code student_name} 与 {@code masked_name}；{@code subject} 与 {@code batchTitle} 采用前后模糊匹配；{@code status} 与 {@code tag} 采用等值匹配。</li>
     *   <li>固定按 {@code upgrade_score DESC, order_num ASC, celebration_id DESC} 排序（若外层调用启用 PageHelper，则由拦截器自动改写分页与 count 语句）。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b><br>
     * 本 Mapper 方法无 {@code @Transactional}、权限及参数校验注解；分页由后台 Controller 的 {@code startPage()} 控制，大屏与导出场景不分页全量拉取。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>若入参 {@code eduCelebration} 为 {@code null} 或属性全为空，动态 {@code <where>} 不追加过滤条件，返回全表记录。</li>
     *   <li>无匹配数据时返回空集合 {@code List}（非 {@code null}）；底层 SQL 异常抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code GET /edu/celebration/list}（{@code EduCelebrationController#list}）</li>
     *       <li>{@code GET /edu/celebration/all}（{@code EduCelebrationController#all}，强制 {@code status="0"}）</li>
     *       <li>{@code POST /edu/celebration/export}（{@code EduCelebrationController#export}）</li>
     *       <li>{@code GET /screen/celebration/list}（{@code DoupiScreenController#getCelebrationList}，强制 {@code status="0"}）</li>
     *     </ul>
     *     经 {@code EduCelebrationServiceImpl#selectEduCelebrationList} 调用本方法。</li>
     *   <li>内部依赖：关联 XML 语句 {@code selectEduCelebrationList}、{@code selectEduCelebrationVo} 与 {@code EduCelebrationResult}。</li>
     *   <li>下游交互：只读查询 MySQL 表 {@code edu_celebration}。</li>
     *   <li>返回流向：返回 {@code List<EduCelebration>} 至 Service/Controller，用于表格分页渲染、Excel 导出及大屏光荣榜滚动展示。</li>
     * </ul>
     *
     * @param eduCelebration 查询过滤条件对象（可为 {@code null}），支持 {@code studentName}、{@code subject}、{@code batchTitle}、{@code status}、{@code tag} 字段过滤
     * @return 符合条件的 {@link EduCelebration} 列表（按提分值降序排列）；无结果时返回空列表
     */
    public List<EduCelebration> selectEduCelebrationList(EduCelebration eduCelebration);

    /**
     * 新增一条提分喜报记录并回填数据库自增主键。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>通过 XML 中 {@code <trim>} 动态过滤非空属性，仅插入有值的业务列及审计列（其中 {@code studentName} 与 {@code batchTitle} 额外要求非空串）。</li>
     *   <li>利用 MyBatis {@code useGeneratedKeys="true"} 与 {@code keyProperty="celebrationId"} 将自增主键回填到入参对象。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b><br>
     * 本 Mapper 方法无 {@code @Transactional}、权限及参数校验注解；上游 {@code EduCelebrationServiceImpl#insertEduCelebration} 与 {@code importCelebration} 均未开启外层事务，单条 {@code INSERT} 依赖数据库自身原子性。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>若必填列（如 {@code student_name}）为空或字段超长、数值精度溢出，数据库将抛出 {@code DataAccessException}（如 {@code DataIntegrityViolationException}）；在批量导入流程中被 Service 逐行捕获记录到失败明细。</li>
     *   <li>高并发导入或新增时自增主键由 InnoDB 分配，不发生主键冲突。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/celebration}（{@code EduCelebrationController#add} → {@code EduCelebrationServiceImpl#insertEduCelebration}）与 {@code POST /edu/celebration/importData}（{@code EduCelebrationController#importData} → {@code EduCelebrationServiceImpl#importCelebration}）→ 本方法。</li>
     *   <li>内部依赖：关联 XML 语句 {@code insertEduCelebration}，执行后自动回填 {@code eduCelebration.celebrationId}。</li>
     *   <li>下游交互：向 MySQL 表 {@code edu_celebration} 插入一行记录。</li>
     *   <li>返回流向：返回受影响行数（成功通常为 {@code 1}）至 Service 层，再经 Controller {@code toAjax} 转为标准响应或计入导入成功条数。</li>
     * </ul>
     *
     * @param eduCelebration 待入库的提分喜报实体（不可为 {@code null}，入库前已由 Service 层补齐脱敏名、提分差值及荣誉标签）
     * @return 数据库受影响行数（插入成功返回 {@code 1}）
     */
    public int insertEduCelebration(EduCelebration eduCelebration);

    /**
     * 根据主键 ID 动态更新提分喜报记录。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>通过 XML 中 {@code <trim prefix="SET">} 仅对非 {@code null} 字段生成更新赋值（{@code studentName} 额外校验非空串）。</li>
     *   <li>按 {@code where celebration_id = #{celebrationId}} 定位目标行并更新记录。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b><br>
     * 本 Mapper 方法无 {@code @Transactional}、权限及参数校验注解；上游 {@code EduCelebrationServiceImpl#updateEduCelebration} 亦未声明事务，单条 {@code UPDATE} 原子执行。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>若 {@code celebrationId} 为 {@code null} 或记录不存在，影响行数为 {@code 0}，不抛异常；若所有待更新属性均为 {@code null} 会导致无效 SQL 语法错误（由上游调用确保至少传入 {@code updateTime}）。</li>
     *   <li>未启用乐观锁版本号，并发修改时遵循后提交覆盖先提交原则。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code PUT /edu/celebration}（{@code EduCelebrationController#edit}）→ {@code EduCelebrationServiceImpl#updateEduCelebration} → 本方法。</li>
     *   <li>内部依赖：关联 XML 语句 {@code updateEduCelebration}。</li>
     *   <li>下游交互：更新 MySQL 表 {@code edu_celebration} 指定行。</li>
     *   <li>返回流向：返回受影响行数至 Service → Controller {@code toAjax}，告知前端修改是否命中有效记录。</li>
     * </ul>
     *
     * @param eduCelebration 待更新的提分喜报实体（必须包含有效 {@code celebrationId}，不可为 {@code null}）
     * @return 数据库受影响行数（命中更新返回 {@code 1}，未找到记录返回 {@code 0}）
     */
    public int updateEduCelebration(EduCelebration eduCelebration);

    /**
     * 根据主键 ID 物理删除单条提分喜报记录。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>执行 {@code delete from edu_celebration where celebration_id = #{celebrationId}} 不可逆物理删除。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b><br>
     * 本 Mapper 方法无 {@code @Transactional}、权限及参数校验注解；当前单删接口由 Service 暴露但 Controller 统一通过批量删除路由对外提供。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>入参为 {@code null} 或主键不存在时返回 {@code 0}，不抛异常；物理删除后数据不可恢复。</li>
     *   <li>底层 SQL 执行异常抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code EduCelebrationServiceImpl#deleteEduCelebrationById}（Service 层单条删除方法，当前 Controller 层未单独暴露路由）→ 本方法。</li>
     *   <li>内部依赖：关联 XML 语句 {@code deleteEduCelebrationById}。</li>
     *   <li>下游交互：物理删除 MySQL 表 {@code edu_celebration} 指定主键记录。</li>
     *   <li>返回流向：返回删除行数给 {@code EduCelebrationServiceImpl}。</li>
     * </ul>
     *
     * @param celebrationId 待删除的提分喜报主键 ID
     * @return 数据库受影响行数（删除成功返回 {@code 1}，记录不存在返回 {@code 0}）
     */
    public int deleteEduCelebrationById(Long celebrationId);

    /**
     * 根据主键 ID 数组批量物理删除提分喜报记录。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>利用 XML 中 {@code <foreach collection="array">} 拼接 {@code IN (...)} 主键列表执行批量物理删除。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b><br>
     * 本 Mapper 方法无 {@code @Transactional}、权限及参数校验注解；权限校验与审计日志由 {@code EduCelebrationController#remove} 负责。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li><b>重要边界：</b>XML 中未对空数组做判空防护，若传入 {@code null} 或长度为 0 的数组会生成非法 SQL {@code IN } 语法并抛出 {@code BadSqlGrammarException}，需由上层路径参数校验保证至少包含 1 个有效 ID。</li>
     *   <li>部分 ID 不存在时仅删除实际存在的记录并返回实际删除数量。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code DELETE /edu/celebration/{celebrationIds}}（{@code EduCelebrationController#remove}）→ {@code EduCelebrationServiceImpl#deleteEduCelebrationByIds} → 本方法。</li>
     *   <li>内部依赖：关联 XML 语句 {@code deleteEduCelebrationByIds}。</li>
     *   <li>下游交互：批量物理删除 MySQL 表 {@code edu_celebration} 中的目标行。</li>
     *   <li>返回流向：返回实际删除行数至 Service → Controller {@code toAjax} 响应前端。</li>
     * </ul>
     *
     * @param celebrationIds 待删除的提分喜报主键 ID 数组（不可为 {@code null} 或空数组）
     * @return 数据库实际删除的记录条数
     */
    public int deleteEduCelebrationByIds(Long[] celebrationIds);

    /**
     * 一键清空提分喜报全表数据（执行 {@code TRUNCATE TABLE}）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>执行 {@code truncate table edu_celebration}，快速释放表数据页并重置自增主键计数器。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b><br>
     * 本 Mapper 方法无 {@code @Transactional}、权限及参数校验注解；注意在 MySQL 中 {@code TRUNCATE TABLE} 属于 DDL 语句，会触发隐式提交且不支持事务回滚。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>空表执行时同样正常返回；全表清空不可恢复，若存在元数据锁等待超时或数据库账号缺少 DROP 权限将抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code DELETE /edu/celebration/clean}（{@code EduCelebrationController#clean}）→ {@code EduCelebrationServiceImpl#cleanEduCelebration} → 本方法。</li>
     *   <li>内部依赖：关联 XML 语句 {@code cleanEduCelebration}。</li>
     *   <li>下游交互：截断清空 MySQL 表 {@code edu_celebration}。</li>
     *   <li>返回流向：返回驱动执行结果值给 Service（Service 层返回 {@code void}，Controller 返回成功提示语）。</li>
     * </ul>
     *
     * @return 语句执行返回值（DDL 截断操作在 MySQL/JDBC 下通常返回 {@code 0}）
     */
    public int cleanEduCelebration();

    /**
     * 查询提分喜报全局或指定考试批次的聚合统计指标（仅统计启用状态 {@code status = '0'} 记录）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>过滤 {@code status = '0'}；若 {@code batchTitle} 非空，则额外按 {@code batch_title = #{batchTitle}} 精确筛选。</li>
     *   <li>在单次聚合查询中统计上榜总人数（{@code totalCount}）、最高提分（{@code maxUpgrade}）、平均提分（{@code avgUpgrade}，保留 1 位小数）、
     *       最高现考分（{@code maxAfterScore}）、600+/550+/500+ 人数（{@code countAbove600}/{@code countAbove550}/{@code countAbove500}）及提分超 100 分人数（{@code countUpgradeOver100}）。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b><br>
     * 本 Mapper 方法无 {@code @Transactional}、权限及参数校验注解（纯只读聚合统计）；大屏免登录接口与后台统计接口共同复用本方法。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>SQL 中全部聚合列均使用 {@code coalesce(..., 0)} 兜底，即使表内无数据或指定批次不存在，也会返回各指标值为 0 的非空 Map，避免空指针或前端 NaN。</li>
     *   <li>{@code batchTitle} 为 {@code null} 或空串时统计全库所有启用喜报。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code GET /edu/celebration/summary}（{@code EduCelebrationController#summary}）</li>
     *       <li>{@code GET /screen/celebration/summary}（{@code DoupiScreenController#getCelebrationSummary}）</li>
     *     </ul>
     *     经 {@code EduCelebrationServiceImpl#selectCelebrationSummary} 调用本方法。</li>
     *   <li>内部依赖：关联 XML 语句 {@code selectCelebrationSummary}（直接映射为 {@code java.util.Map}）。</li>
     *   <li>下游交互：只读聚合查询 MySQL 表 {@code edu_celebration}。</li>
     *   <li>返回流向：返回包含 8 项聚合统计指标的 {@code Map<String, Object>} 至前端渲染顶部 KPI 指标卡片。</li>
     * </ul>
     *
     * @param batchTitle 可选考试届别/批次标题（精确匹配 {@code edu_celebration.batch_title}）；为 {@code null} 或空串时统计全量启用记录
     * @return 聚合统计结果 Map（键包含 {@code totalCount}、{@code maxUpgrade}、{@code avgUpgrade}、{@code maxAfterScore}、{@code countAbove600}、{@code countAbove550}、{@code countAbove500}、{@code countUpgradeOver100}）
     */
    // 使用 Map 承载多维度动态聚合 KPI，避免为大屏与管理端通用指标单独维护冗余 DTO
    public Map<String, Object> selectCelebrationSummary(String batchTitle);

    /**
     * 按考试届别批次分组查询所有有效批次清单及各批次概要指标。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>过滤掉 {@code batch_title} 为 {@code NULL} 或去除空白后为空串的脏记录，按 {@code batch_title} 分组。</li>
     *   <li>统计每批人数（{@code totalCount}）、最高提分（{@code maxUpgrade}）、平均提分（{@code avgUpgrade}）与最新录入时间（{@code latestTime}）。</li>
     *   <li>按 {@code max(create_time) DESC, max(celebration_id) DESC} 排列，保证最近导入或维护的批次优先展示。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b><br>
     * 本 Mapper 方法无 {@code @Transactional}、权限及参数校验注解（纯只读分组查询）。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>注意底层 SQL 未限定 {@code status = '0'}，因此含停用记录的批次也会出现在批次列表中，方便管理端切换查看与维护。</li>
     *   <li>无有效批次记录时返回空集合 {@code List}，不返回 {@code null}；SQL 异常抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code GET /edu/celebration/batches}（{@code EduCelebrationController#batches}）</li>
     *       <li>{@code GET /screen/celebration/batches}（{@code DoupiScreenController#getCelebrationBatches}）</li>
     *     </ul>
     *     经 {@code EduCelebrationServiceImpl#selectCelebrationBatchList} 调用本方法。</li>
     *   <li>内部依赖：关联 XML 语句 {@code selectCelebrationBatchList}。</li>
     *   <li>下游交互：只读分组查询 MySQL 表 {@code edu_celebration}。</li>
     *   <li>返回流向：返回 {@code List<Map<String, Object>>} 至前端，用于渲染考试批次下拉筛选器及批次切换按钮。</li>
     * </ul>
     *
     * @return 按最新时间倒序排列的批次汇总集合，每项 Map 包含 {@code batchTitle}、{@code totalCount}、{@code maxUpgrade}、{@code avgUpgrade}、{@code latestTime}；无数据时返回空列表
     */
    public List<Map<String, Object>> selectCelebrationBatchList();
}
