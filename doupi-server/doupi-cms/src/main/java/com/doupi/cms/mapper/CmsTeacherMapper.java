package com.doupi.cms.mapper;

import java.util.List;
import com.doupi.cms.domain.CmsTeacher;

/**
 * 官网名师天团数据访问层 Mapper 接口
 * <p>
 * 所属模块：{@code doupi-cms}（官网内容管理模块）<br>
 * 所属分层：{@code Mapper}（MyBatis 持久层接口）<br>
 * 核心职责：负责官网“名师天团”师资档案表（{@code doupi_cms_teacher}）的单条查询、条件列表查询、新增、动态更新以及单条/批量物理删除等持久化操作。<br>
 * 整体功能定位：作为后台师资维护与官网前台师资展示共享的底层数据访问入口，将 Java 实体 {@link CmsTeacher} 与对应 MyBatis XML SQL 映射解耦。
 * </p>
 * <p>
 * 依赖核心组件与框架：
 * <ul>
 *     <li>MyBatis 框架及映射文件：{@code doupi-cms/src/main/resources/mapper/cms/CmsTeacherMapper.xml}</li>
 *     <li>领域实体：{@link com.doupi.cms.domain.CmsTeacher}（映射表 {@code doupi_cms_teacher}）</li>
 * </ul>
 * 业务定位与适用场景：适用于校园官网后台行政/宣传人员维护名师介绍、职级头衔、任教学科、荣誉标签、排序与上下架状态，以及官网前台按展示状态拉取师资列表。
 * </p>
 * <p>
 * 【调用总览】
 * <ul>
 *     <li>上游调用方：
 *         <ul>
 *             <li>{@code com.doupi.cms.service.impl.CmsPortalServiceImpl}（直接注入并调用 {@code selectTeacherById}、{@code selectTeacherList}、{@code insertTeacher}、{@code updateTeacher}、{@code deleteTeacherByIds}）</li>
 *             <li>间接 HTTP 入口（经由 {@code ICmsPortalService}）：
 *                 <ul>
 *                     <li>管理后台：{@code com.doupi.cms.controller.CmsPortalController}（{@code /cms/teacher/list}、{@code /cms/teacher/{teacherId}}、{@code POST/PUT /cms/teacher}、{@code DELETE /cms/teacher/{teacherIds}}）</li>
 *                     <li>官网公开门户：{@code com.doupi.cms.controller.CmsPublicController#getTeachers}（{@code GET /api/public/v1/cms/teachers}）</li>
 *                 </ul>
 *             </li>
 *         </ul>
 *     </li>
 *     <li>下游依赖：
 *         <ul>
 *             <li>MyBatis XML 映射：{@code CmsTeacherMapper.xml}（namespace 为 {@code com.doupi.cms.mapper.CmsTeacherMapper}）</li>
 *             <li>MySQL 数据库表：{@code doupi_cms_teacher}</li>
 *         </ul>
 *     </li>
 * </ul>
 * </p>
 * 
 * @author doupi
 */
public interface CmsTeacherMapper 
{
    /**
     * 根据名师主键 ID 查询单条名师档案详情
     * <p>
     * 核心执行步骤：
     * <ol>
     *     <li>通过 MyBatis 执行 {@code CmsTeacherMapper.xml} 中 {@code id="selectTeacherById"} 的查询语句；</li>
     *     <li>复用 {@code selectTeacherVo} 字段片段，从 {@code doupi_cms_teacher} 表按主键 {@code teacher_id} 精确检索全量展示列；</li>
     *     <li>依据 {@code CmsTeacherResult} 结果映射装配为 {@link CmsTeacher} 领域对象返回。</li>
     * </ol>
     * 事务与校验说明：
     * <ul>
     *     <li>事务控制：本接口方法不声明 {@code @Transactional}，默认以只读查询参与当前数据库连接（或上游事务）；</li>
     *     <li>权限校验：Mapper 层无权限注解，由上游 {@code CmsPortalController#getTeacher} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:teacher:list')")} 校验；</li>
     *     <li>参数校验：Mapper 层无 {@code @Validated}/{@code @Valid} 注解，入参合法性由上游 Controller 路径参数绑定保障。</li>
     * </ul>
     * 边界情况说明：
     * <ul>
     *     <li>当 {@code teacherId} 为 {@code null} 或数据库中不存在对应记录时，查询无命中行并返回 {@code null}；</li>
     *     <li>本查询不附带 {@code status} 过滤条件，已隐藏（{@code status='1'}）的名师档案在后台同样可被查出用于编辑恢复。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code GET /cms/teacher/{teacherId}}（{@code CmsPortalController#getTeacher}） → {@code CmsPortalServiceImpl#selectTeacherById} → {@code CmsTeacherMapper#selectTeacherById}</li>
     *     <li>内部依赖：{@code CmsTeacherMapper.xml#selectTeacherById}、SQL 片段 {@code selectTeacherVo}、结果映射 {@code CmsTeacherResult}</li>
     *     <li>下游交互：只读查询 MySQL 表 {@code doupi_cms_teacher}（按主键 {@code teacher_id} 精确查找）</li>
     *     <li>返回流向：返回 {@link CmsTeacher} 至 {@code CmsPortalServiceImpl#selectTeacherById}，最终由 {@code CmsPortalController#getTeacher} 封装为 {@code AjaxResult} 返回给管理后台详情/编辑表单</li>
     * </ul>
     * </p>
     *
     * @param teacherId 名师主键 ID（对应列 {@code teacher_id}），非空正整数；为 {@code null} 时 SQL 条件不命中返回 {@code null}
     * @return 命中的 {@link CmsTeacher} 名师实体对象；当记录不存在时返回 {@code null}
     * @throws org.springframework.dao.DataAccessException 当数据库连接异常或 SQL 执行异常时，由 Spring-MyBatis 桥接层转换抛出并交由全局异常处理器捕获
     */
    public CmsTeacher selectTeacherById(Long teacherId);

    /**
     * 按多维度条件动态查询名师天团列表
     * <p>
     * 核心执行步骤：
     * <ol>
     *     <li>通过 MyBatis 执行 {@code CmsTeacherMapper.xml} 中 {@code id="selectTeacherList"} 的动态查询；</li>
     *     <li>复用 {@code selectTeacherVo} 字段片段，并依据入参对象属性按需拼接 {@code <where>} 条件：
     *         <ul>
     *             <li>{@code name} 非空非空串时执行模糊匹配 {@code name like concat('%', #{name}, '%')}；</li>
     *             <li>{@code subject}、{@code category}、{@code groupName}、{@code status} 非空非空串时执行等值精确匹配；</li>
     *         </ul>
     *     </li>
     *     <li>按 {@code sort_order asc, teacher_id asc} 排序返回结果列表，确保同排序权重下展示顺序稳定可预期。</li>
     * </ol>
     * 事务与校验说明：
     * <ul>
     *     <li>事务控制：无独立 {@code @Transactional}，作为纯读 SQL 执行；</li>
     *     <li>权限校验：Mapper 层无权限注解；管理后台路径由 {@code CmsPortalController#listTeacher} 校验 {@code @PreAuthorize("@ss.hasPermi('cms:teacher:list')")}，官网公开路径 {@code CmsPublicController#getTeachers} 为免登录游客查询但会强制设置 {@code status="0"}；</li>
     *     <li>参数校验：Mapper 层无 {@code @Validated}/{@code @Valid} 注解，所有过滤条件均为可选。</li>
     * </ul>
     * 边界情况说明：
     * <ul>
     *     <li>当入参 {@code teacher} 为 {@code null} 或全部筛选字段为空时，{@code <where>} 不生成过滤条件，返回全表按排序号升序排列的名师列表；</li>
     *     <li>当无符合条件的数据时，MyBatis 返回空 {@link List}（非 {@code null}）；</li>
     *     <li>若上游存在 PageHelper 分页上下文，本查询会自动被拦截器改写为分页查询。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：
     *         <ul>
     *             <li>管理后台：{@code GET /cms/teacher/list}（{@code CmsPortalController#listTeacher}） → {@code CmsPortalServiceImpl#selectTeacherList} → {@code CmsTeacherMapper#selectTeacherList}</li>
     *             <li>官网门户：{@code GET /api/public/v1/cms/teachers}（{@code CmsPublicController#getTeachers}，强制 {@code status="0"}） → {@code CmsPortalServiceImpl#selectTeacherList} → {@code CmsTeacherMapper#selectTeacherList}</li>
     *         </ul>
     *     </li>
     *     <li>内部依赖：{@code CmsTeacherMapper.xml#selectTeacherList}、SQL 片段 {@code selectTeacherVo}、结果映射 {@code CmsTeacherResult}</li>
     *     <li>下游交互：只读查询 MySQL 表 {@code doupi_cms_teacher}</li>
     *     <li>返回流向：返回 {@code List<CmsTeacher>} 至 {@code CmsPortalServiceImpl#selectTeacherList}，管理后台封装为 {@code TableDataInfo} 分页表格数据，官网门户封装为 {@code AjaxResult} 供前台渲染师资团队列表</li>
     * </ul>
     * </p>
     *
     * @param teacher 查询条件承载对象 {@link CmsTeacher}，支持按 {@code name}（模糊）、{@code subject}（学科）、{@code category}（类别：{@code principal}/{@code special}/{@code backbone}）、{@code groupName}（群组：{@code management}/{@code faculty}）、{@code status}（状态：{@code 0}-显示/{@code 1}-隐藏）过滤
     * @return 符合条件的名师实体列表（按 {@code sort_order asc, teacher_id asc} 排序）；无匹配记录时返回空集合
     * @throws org.springframework.dao.DataAccessException 当数据库访问失败或 SQL 执行异常时由框架抛出
     */
    public List<CmsTeacher> selectTeacherList(CmsTeacher teacher);

    /**
     * 新增一条官网名师天团记录并回填自增主键
     * <p>
     * 核心执行步骤：
     * <ol>
     *     <li>通过 MyBatis 执行 {@code CmsTeacherMapper.xml} 中 {@code id="insertTeacher"} 的插入语句；</li>
     *     <li>在 SQL 层利用 {@code coalesce(...)} 为未传入的可选字段填充默认值，避免空值破坏前端渲染或唯一约束：
     *         <ul>
     *             <li>{@code slug} 为 {@code null} 时自动生成 {@code concat('t-', uuid_short())} 作为唯一 URL 标识；</li>
     *             <li>{@code category} 默认 {@code 'special'}、{@code groupName} 默认 {@code 'faculty'}、{@code tags} 默认空串 {@code ''}；</li>
     *             <li>{@code years} 默认 {@code 10}、{@code status} 默认 {@code '0'}（显示）、{@code sortOrder} 默认 {@code 0}；</li>
     *         </ul>
     *     </li>
     *     <li>写入数据库当前时间 {@code sysdate()} 至 {@code create_time} 列；</li>
     *     <li>借助 {@code useGeneratedKeys="true" keyProperty="teacherId"} 将数据库生成的自增主键回写到入参 {@code teacher.teacherId}。</li>
     * </ol>
     * 事务与校验说明：
     * <ul>
     *     <li>事务控制：本方法与当前上游 {@code CmsPortalServiceImpl#insertTeacher} 均未显式标注 {@code @Transactional}，按单条 SQL 自动提交执行；</li>
     *     <li>权限校验：Mapper 层无权限注解，由上游 {@code CmsPortalController#addTeacher} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:teacher:add')")} 校验并记录 {@code @Log} 审计日志；</li>
     *     <li>参数校验：Mapper 层无 {@code @Validated}/{@code @Valid} 注解，数据库非空约束与唯一索引作为最终数据防线。</li>
     * </ul>
     * 边界情况说明：
     * <ul>
     *     <li>若入参 {@code teacher} 为 {@code null} 或缺失表必填列（如 {@code name}），将触发数据库完整性约束异常；</li>
     *     <li>若显式传入了与存量记录重复的 {@code slug}，且表存在唯一索引，则会抛出主键/唯一键冲突异常；</li>
     *     <li>注意 SQL 使用 {@code coalesce} 仅针对 {@code NULL} 兜底，若传入空字符串 {@code ""} 则会原样入库而非走默认值。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code POST /cms/teacher}（{@code CmsPortalController#addTeacher}） → {@code CmsPortalServiceImpl#insertTeacher} → {@code CmsTeacherMapper#insertTeacher}</li>
     *     <li>内部依赖：{@code CmsTeacherMapper.xml#insertTeacher}（配置 {@code useGeneratedKeys="true"} 与 {@code keyProperty="teacherId"}）</li>
     *     <li>下游交互：向 MySQL 表 {@code doupi_cms_teacher} 插入新记录，并回填主键至入参对象</li>
     *     <li>返回流向：返回受影响行数 {@code int} 至 {@code CmsPortalServiceImpl#insertTeacher}，由 {@code CmsPortalController#addTeacher} 调用 {@code toAjax(int)} 转为成功/失败响应</li>
     * </ul>
     * </p>
     *
     * @param teacher 待新增的名师实体对象 {@link CmsTeacher}，包含姓名、学科、头衔、简介、头像、排序等字段；执行成功后其 {@code teacherId} 属性会被自动回填
     * @return 受影响的数据库行数（正常插入成功返回 {@code 1}）
     * @throws org.springframework.dao.DataAccessException 当触发非空约束、唯一索引冲突（如 {@code slug} 重复）或数据库通信异常时抛出，由全局异常处理器捕获
     */
    public int insertTeacher(CmsTeacher teacher);

    /**
     * 根据主键 ID 动态更新名师天团记录
     * <p>
     * 核心执行步骤：
     * <ol>
     *     <li>通过 MyBatis 执行 {@code CmsTeacherMapper.xml} 中 {@code id="updateTeacher"} 的动态更新语句；</li>
     *     <li>在 {@code <set>} 块中按字段类型执行差异化判空拼接：
     *         <ul>
     *             <li>核心标识字段 {@code slug}、{@code name}、{@code subject}、{@code title} 要求同时满足 {@code != null and != ''} 才更新，防止误传空串覆盖关键展示信息；</li>
     *             <li>扩展字段 {@code category}、{@code groupName}、{@code tags}、{@code bio}、{@code quote}、{@code years}、{@code achievement}、{@code avatarUrl}、{@code status}、{@code sortOrder} 仅校验 {@code != null}，允许前端显式传空串清空原有内容；</li>
     *         </ul>
     *     </li>
     *     <li>无条件刷新 {@code update_time = sysdate()}，并按 {@code where teacher_id = #{teacherId}} 精确限定更新目标行。</li>
     * </ol>
     * 事务与校验说明：
     * <ul>
     *     <li>事务控制：本方法与当前上游 {@code CmsPortalServiceImpl#updateTeacher} 均未显式标注 {@code @Transactional}，按单条 SQL 自动提交执行；</li>
     *     <li>权限校验：Mapper 层无权限注解，由上游 {@code CmsPortalController#editTeacher} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:teacher:edit')")} 校验并记录 {@code @Log} 操作日志；</li>
     *     <li>参数校验：Mapper 层无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul>
     * 边界情况说明：
     * <ul>
     *     <li>当 {@code teacher.teacherId} 为 {@code null} 或数据库中不存在该主键时，SQL 执行不会报错但命中 0 行，返回 {@code 0}；</li>
     *     <li>并发修改场景下本语句未带乐观锁版本号（{@code version}），采用后写覆盖（Last-Write-Wins）策略；</li>
     *     <li>由于 {@code update_time = sysdate()} 始终存在于 {@code <set>} 中，即使所有业务字段均为 {@code null} 也不会产生语法错误的空 SET 子句。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code PUT /cms/teacher}（{@code CmsPortalController#editTeacher}） → {@code CmsPortalServiceImpl#updateTeacher} → {@code CmsTeacherMapper#updateTeacher}</li>
     *     <li>内部依赖：{@code CmsTeacherMapper.xml#updateTeacher}</li>
     *     <li>下游交互：更新 MySQL 表 {@code doupi_cms_teacher} 中指定 {@code teacher_id} 的记录</li>
     *     <li>返回流向：返回受影响行数 {@code int} 至 {@code CmsPortalServiceImpl#updateTeacher}，由 {@code CmsPortalController#editTeacher} 经 {@code toAjax(int)} 转为 {@code AjaxResult} 返回管理后台</li>
     * </ul>
     * </p>
     *
     * @param teacher 待更新的名师实体对象 {@link CmsTeacher}，必须携带有效的 {@code teacherId} 主键，其余需变更字段按非空赋值
     * @return 受影响的数据库行数（命中并更新返回 {@code 1}，主键不存在返回 {@code 0}）
     * @throws org.springframework.dao.DataAccessException 当唯一约束冲突（如修改后的 {@code slug} 与其他记录重复）或数据库执行异常时抛出
     */
    public int updateTeacher(CmsTeacher teacher);

    /**
     * 根据主键 ID 物理删除单条名师天团记录
     * <p>
     * 核心执行步骤：
     * <ol>
     *     <li>通过 MyBatis 执行 {@code CmsTeacherMapper.xml} 中 {@code id="deleteTeacherById"} 的删除语句；</li>
     *     <li>按 {@code where teacher_id = #{teacherId}} 从 {@code doupi_cms_teacher} 表直接物理删除单条记录。</li>
     * </ol>
     * 事务与校验说明：
     * <ul>
     *     <li>事务控制：Mapper 层无 {@code @Transactional}，默认随当前连接自动提交或加入调用方事务；</li>
     *     <li>权限校验：Mapper 层无权限注解，未来新增上游调用方时须在 Controller/Service 层显式补齐删除权限校验；</li>
     *     <li>参数校验：Mapper 层无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul>
     * 边界情况说明：
     * <ul>
     *     <li>当 {@code teacherId} 为 {@code null} 或记录不存在/已被并发删除时，不会抛出异常，返回受影响行数 {@code 0}；</li>
     *     <li>注意本操作为硬删除（物理删除），删除后无法通过逻辑删除标记恢复，若需下架隐藏应改用 {@link #updateTeacher(CmsTeacher)} 将 {@code status} 设为 {@code "1"}。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：当前代码库中暂无直接上游 Service/Controller 调用（管理后台删除统一走批量接口 {@link #deleteTeacherByIds(Long[])}），作为单条删除的持久层标准预留方法</li>
     *     <li>内部依赖：{@code CmsTeacherMapper.xml#deleteTeacherById}</li>
     *     <li>下游交互：物理删除 MySQL 表 {@code doupi_cms_teacher} 中的单条记录</li>
     *     <li>返回流向：返回受影响行数 {@code int} 供调用方判断删除是否命中目标行</li>
     * </ul>
     * </p>
     *
     * @param teacherId 待删除的名师主键 ID（对应列 {@code teacher_id}）
     * @return 受影响的数据库行数（删除成功返回 {@code 1}，记录不存在返回 {@code 0}）
     * @throws org.springframework.dao.DataAccessException 当数据库访问异常或受外键约束阻断时由框架抛出
     */
    public int deleteTeacherById(Long teacherId);

    /**
     * 根据主键 ID 数组批量物理删除名师天团记录
     * <p>
     * 核心执行步骤：
     * <ol>
     *     <li>通过 MyBatis 执行 {@code CmsTeacherMapper.xml} 中 {@code id="deleteTeacherByIds"} 的批量删除语句；</li>
     *     <li>借助 {@code <foreach item="id" collection="array" open="(" separator="," close=")">} 展开入参数组并生成 {@code where teacher_id in (?, ?, ...)}；</li>
     *     <li>一次性从 {@code doupi_cms_teacher} 表物理删除所有命中的名师记录。</li>
     * </ol>
     * 事务与校验说明：
     * <ul>
     *     <li>事务控制：本方法与上游 {@code CmsPortalServiceImpl#deleteTeacherByIds} 均未显式标注 {@code @Transactional}，依托单条批量 {@code DELETE} 语句自身的数据库原子性执行；</li>
     *     <li>权限校验：Mapper 层无权限注解，由上游 {@code CmsPortalController#removeTeacher} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:teacher:remove')")} 校验并记录 {@code @Log} 操作日志；</li>
     *     <li>参数校验：Mapper 层无 {@code @Validated}/{@code @Valid} 注解，但上游 {@code CmsPortalServiceImpl#deleteTeacherByIds} 已前置拦截 {@code ids == null || ids.length == 0} 并直接返回 {@code 0}。</li>
     * </ul>
     * 边界情况说明：
     * <ul>
     *     <li>严禁直接向本 Mapper 传入 {@code null} 或空数组 {@code new Long[0]}，否则 XML 中的 {@code <foreach>} 会生成非法 SQL {@code teacher_id in ()} 导致语法异常，调用前必须保证数组非空；</li>
     *     <li>数组中部分 ID 不存在或已被并发删除时，仅删除仍存在的记录并返回实际删除行数；全部不存在时返回 {@code 0}；</li>
     *     <li>本操作为批量硬删除，不可逆，若仅需前端隐藏请改用更新状态为 {@code "1"}。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DELETE /cms/teacher/{teacherIds}}（{@code CmsPortalController#removeTeacher}） → {@code CmsPortalServiceImpl#deleteTeacherByIds}（空数组拦截） → {@code CmsTeacherMapper#deleteTeacherByIds}</li>
     *     <li>内部依赖：{@code CmsTeacherMapper.xml#deleteTeacherByIds}（{@code <foreach collection="array">}）</li>
     *     <li>下游交互：批量物理删除 MySQL 表 {@code doupi_cms_teacher} 中的匹配记录</li>
     *     <li>返回流向：返回实际删除行数 {@code int} 至 {@code CmsPortalServiceImpl#deleteTeacherByIds}，由 {@code CmsPortalController#removeTeacher} 经 {@code toAjax(int)} 转为 {@code AjaxResult} 返回管理后台</li>
     * </ul>
     * </p>
     *
     * @param teacherIds 待批量删除的名师主键 ID 数组，必须非 {@code null} 且长度至少为 1
     * @return 实际被删除的数据库记录总数（范围 {@code 0 .. teacherIds.length}）
     * @throws org.springframework.dao.DataAccessException 当传入空数组引发 SQL 语法错误或数据库连接/执行异常时由框架抛出
     */
    public int deleteTeacherByIds(Long[] teacherIds);
}
