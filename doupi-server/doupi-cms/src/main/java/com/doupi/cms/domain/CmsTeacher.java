package com.doupi.cms.domain;

import com.doupi.common.annotation.Excel;
import com.doupi.common.core.domain.BaseEntity;

/**
 * 官网名师天团实体类（映射数据库表 {@code doupi_cms_teacher}）。
 *
 * <p><b>所属分层：</b>Entity/Domain/DTO/VO（领域实体类，同时复用为查询条件入参与接口响应数据载体）。</p>
 * <p><b>所属模块：</b>{@code doupi-cms}（学校官网 CMS 内容管理模块）。</p>
 *
 * <p><b>核心职责与功能定位：</b></p>
 * <ul>
 *   <li>映射并承载 MySQL 表 {@code doupi_cms_teacher} 的单条名师档案记录，涵盖身份标识（{@code teacherId}/{@code slug}）、
 *       基础履历（{@code name}/{@code subject}/{@code title}/{@code bio}/{@code quote}/{@code years}/{@code achievement}）、
 *       分类分组（{@code category}/{@code groupName}/{@code tags}）、视觉素材（{@code avatarUrl}）及展示控制（{@code status}/{@code sortOrder}）。</li>
 *   <li>在后端分层流转中同时承担三重角色：Spring MVC 请求参数/JSON 请求体绑定对象、MyBatis 动态 SQL 条件与持久化参数对象、
 *       以及管理后台/官网门户接口的 JSON 响应序列化模型。</li>
 *   <li>通过 {@link Excel} 注解声明可导出字段元数据，支持借助公共工具 {@code ExcelUtil} 完成名师名录报表导出。</li>
 * </ul>
 *
 * <p><b>核心依赖组件与框架：</b></p>
 * <ul>
 *   <li>{@link BaseEntity}：提供 {@link java.io.Serializable} 序列化支持及通用审计字段（本表实际在 MyBatis 中映射了
 *       {@code createTime -> create_time} 与 {@code updateTime -> update_time}；基类其余字段 {@code searchValue}、{@code createBy}、
 *       {@code updateBy}、{@code remark}、{@code params} 在 {@code doupi_cms_teacher} 中暂无对应物理列）。</li>
 *   <li>{@link Excel}：框架自定义 POI 导出注解，用于配置导出表头名称及状态码字典转换表达式。</li>
 *   <li>MyBatis XML（{@code CmsTeacherMapper.xml}）：通过 {@code CmsTeacherResult} 完成列与属性的 ORM 双向映射。</li>
 *   <li>Jackson / Spring MVC：基于标准 JavaBean Getter/Setter 完成 HTTP 请求反序列化与响应 JSON 序列化。</li>
 * </ul>
 *
 * <p><b>业务定位与适用场景：</b></p>
 * <ul>
 *   <li>管理后台「官网名师天团」维护场景：列表条件检索、单条详情回显、新增名师、修改名师资料与展示状态、批量删除。</li>
 *   <li>学校官网门户公开展示场景：面向游客免登录展示处于显示状态（{@code status = "0"}）的校级领导与学科名师介绍。</li>
 *   <li>与教务模块 {@code EduTeacher}（校内教职工排课与行政数据）隔离，本实体仅面向对外宣传的官网师资介绍内容。</li>
 * </ul>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code com.doupi.cms.controller.CmsPortalController}：
 *           {@code GET /cms/teacher/list}（{@code listTeacher}，作为查询条件与表格行数据）、
 *           {@code GET /cms/teacher/{teacherId}}（{@code getTeacher}，作为详情返回数据）、
 *           {@code POST /cms/teacher}（{@code addTeacher}，接收 JSON 请求体）、
 *           {@code PUT /cms/teacher}（{@code editTeacher}，接收 JSON 请求体）。</li>
 *       <li>{@code com.doupi.cms.controller.CmsPublicController}：
 *           {@code GET /api/public/v1/cms/teachers}（{@code getTeachers}，接收前端筛选条件并强制调用 {@code setStatus("0")} 仅查公开数据）。</li>
 *       <li>{@code com.doupi.cms.service.ICmsPortalService} / {@code com.doupi.cms.service.impl.CmsPortalServiceImpl}：
 *           {@code selectTeacherList}、{@code selectTeacherById}、{@code insertTeacher}、{@code updateTeacher}。</li>
 *       <li>{@code com.doupi.cms.mapper.CmsTeacherMapper}：
 *           {@code selectTeacherById}、{@code selectTeacherList}、{@code insertTeacher}、{@code updateTeacher}。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖关系：</b>
 *     <ul>
 *       <li>父类：{@code com.doupi.common.core.domain.BaseEntity}。</li>
 *       <li>注解：{@code com.doupi.common.annotation.Excel}。</li>
 *       <li>持久化映射：{@code doupi-cms/src/main/resources/mapper/cms/CmsTeacherMapper.xml} -&gt; 数据库表 {@code doupi_cms_teacher}。</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * @author doupi
 */
public class CmsTeacher extends BaseEntity
{
    /**
     * Java 序列化版本唯一标识。
     * 显式固定为 1L，避免类结构新增注释或非破坏性变动时导致默认生成的 serialVersionUID 变化，
     * 从而防止 Redis 缓存、会话或远程传输反序列化抛出 InvalidClassException。
     */
    private static final long serialVersionUID = 1L;

    /**
     * 名师主键 ID。
     * <ul>
     *   <li>对应数据库列：{@code doupi_cms_teacher.teacher_id}，类型 {@code BIGINT NOT NULL AUTO_INCREMENT}，主键（PRIMARY KEY）。</li>
     *   <li>生成规则：新增记录时由数据库自增生成，并通过 {@code CmsTeacherMapper.xml#insertTeacher} 的
     *       {@code useGeneratedKeys="true" keyProperty="teacherId"} 回填到当前实体对象中。</li>
     *   <li>业务用途：单条详情查询（{@code selectTeacherById}）、更新定位（{@code where teacher_id = #{teacherId}}）以及列表次级排序键。</li>
     * </ul>
     */
    private Long teacherId;

    /**
     * URL 别名 / 业务唯一标识（用于官网友好路由定位）。
     * <ul>
     *   <li>对应数据库列：{@code doupi_cms_teacher.slug}，类型 {@code VARCHAR(64) NOT NULL}，唯一索引 {@code uk_slug}。</li>
     *   <li>取值示例：{@code "wang-zhong"}、{@code "meng-zhaokui"} 等小写英文短横线格式。</li>
     *   <li>兜底规则：新增时若为 {@code null}，{@code CmsTeacherMapper.xml#insertTeacher} 会通过
     *       {@code coalesce(#{slug}, concat('t-', uuid_short()))} 自动生成唯一别名；更新时仅在非空且非空串时覆盖。</li>
     * </ul>
     */
    private String slug;

    /**
     * 教师姓名。
     * <ul>
     *   <li>对应数据库列：{@code doupi_cms_teacher.name}，类型 {@code VARCHAR(64) NOT NULL}。</li>
     *   <li>查询行为：在 {@code CmsTeacherMapper.xml#selectTeacherList} 中参与模糊匹配（{@code name like concat('%', #{name}, '%')}）。</li>
     *   <li>Excel 导出：标注 {@code @Excel(name = "教师姓名")}，导出列标题为“教师姓名”。</li>
     * </ul>
     */
    @Excel(name = "教师姓名")
    private String name;

    /**
     * 任教学科（如“语文”“数学”“英语”“化学”“历史”）。
     * <ul>
     *   <li>对应数据库列：{@code doupi_cms_teacher.subject}，类型 {@code VARCHAR(32) NOT NULL}。</li>
     *   <li>查询行为：在 {@code CmsTeacherMapper.xml#selectTeacherList} 中参与精确等值匹配（{@code subject = #{subject}}）。</li>
     *   <li>Excel 导出：标注 {@code @Excel(name = "任教学科")}，导出列标题为“任教学科”。</li>
     * </ul>
     */
    @Excel(name = "任教学科")
    private String subject;

    /**
     * 职级头衔（如“校长”“副校长”“化学特级教师”“语文学科首席教师”）。
     * <ul>
     *   <li>对应数据库列：{@code doupi_cms_teacher.title}，类型 {@code VARCHAR(64) NOT NULL}。</li>
     *   <li>更新规则：{@code updateTeacher} 中仅当非 {@code null} 且非空串时才更新该列。</li>
     *   <li>Excel 导出：标注 {@code @Excel(name = "职级头衔")}，导出列标题为“职级头衔”。</li>
     * </ul>
     */
    @Excel(name = "职级头衔")
    private String title;

    /**
     * 名师类别编码（用于官网师资分类筛选与标签分组）。
     * <ul>
     *   <li>对应数据库列：{@code doupi_cms_teacher.category}，类型 {@code VARCHAR(32) NOT NULL DEFAULT 'faculty'}。</li>
     *   <li>字典 / 枚举约定值：
     *     <ul>
     *       <li>{@code "principal"}：校级领导</li>
     *       <li>{@code "special"}：特级教师</li>
     *       <li>{@code "backbone"}：骨干教师</li>
     *     </ul>
     *   </li>
     *   <li>默认值差异说明：DDL 建表默认值为 {@code 'faculty'}，而 {@code CmsTeacherMapper.xml#insertTeacher}
     *       在入参为 {@code null} 时通过 {@code coalesce(#{category}, 'special')} 兜底写入 {@code 'special'}。</li>
     *   <li>查询行为：在 {@code selectTeacherList} 中参与精确等值筛选（{@code category = #{category}}）。</li>
     * </ul>
     */
    private String category;

    /**
     * 所属师资群组编码（用于官网板块大类归属，区分校领导管理层与一线学科名师）。
     * <ul>
     *   <li>对应数据库列：{@code doupi_cms_teacher.group_name}，类型 {@code VARCHAR(32) NOT NULL DEFAULT 'faculty'}。</li>
     *   <li>字典 / 枚举约定值：
     *     <ul>
     *       <li>{@code "management"}：管理层</li>
     *       <li>{@code "faculty"}：学科名师（新增为空时 Mapper 中 {@code coalesce(#{groupName}, 'faculty')} 默认取此值）</li>
     *     </ul>
     *   </li>
     *   <li>查询行为：在 {@code selectTeacherList} 中参与精确等值筛选（{@code group_name = #{groupName}}）。</li>
     * </ul>
     */
    private String groupName;

    /**
     * 荣誉标签列表字符串（多个标签以英文逗号 {@code ","} 分隔，如 {@code "中学正高级教师,化学特级教师,国际奥赛金牌教练"}）。
     * <ul>
     *   <li>对应数据库列：{@code doupi_cms_teacher.tags}，类型 {@code VARCHAR(255) DEFAULT ''}。</li>
     *   <li>兜底规则：新增为空时 {@code insertTeacher} 通过 {@code coalesce(#{tags}, '')} 写入空串，避免前端按逗号拆分时出现空值异常。</li>
     * </ul>
     */
    private String tags;

    /**
     * 生平履历与名校背景详细介绍（支持较长文本段落）。
     * <ul>
     *   <li>对应数据库列：{@code doupi_cms_teacher.bio}，类型 {@code TEXT}，允许为空。</li>
     *   <li>更新规则：{@code updateTeacher} 仅判断 {@code bio != null}，允许传空串 {@code ""} 清空已有简介。</li>
     * </ul>
     */
    private String bio;

    /**
     * 治学格言 / 教学名言金句（用于官网名师卡片或详情页高亮展示）。
     * <ul>
     *   <li>对应数据库列：{@code doupi_cms_teacher.quote}，类型 {@code VARCHAR(255) DEFAULT ''}。</li>
     *   <li>更新规则：{@code updateTeacher} 仅判断 {@code quote != null}，允许传空串清空。</li>
     * </ul>
     */
    private String quote;

    /**
     * 教龄（单位：年，表注释为“深耕高中备考教龄”）。
     * <ul>
     *   <li>对应数据库列：{@code doupi_cms_teacher.years}，类型 {@code INT DEFAULT 10}。</li>
     *   <li>兜底规则：新增为 {@code null} 时，{@code insertTeacher} 使用 {@code coalesce(#{years}, 10)} 写入默认教龄 10 年。</li>
     *   <li>Excel 导出：标注 {@code @Excel(name = "教龄(年)")}，导出列标题为“教龄(年)”。</li>
     * </ul>
     */
    @Excel(name = "教龄(年)")
    private Integer years;

    /**
     * 突出战绩 / 标杆荣誉（如“享受国务院特殊津贴专家”“湖北省特级教师”）。
     * <ul>
     *   <li>对应数据库列：{@code doupi_cms_teacher.achievement}，类型 {@code VARCHAR(255) DEFAULT ''}。</li>
     *   <li>更新规则：{@code updateTeacher} 仅判断 {@code achievement != null}，支持传空串清空。</li>
     * </ul>
     */
    private String achievement;

    /**
     * 名师正面肖像图访问 URL。
     * <ul>
     *   <li>对应数据库列：{@code doupi_cms_teacher.avatar_url}，类型 {@code VARCHAR(512) DEFAULT ''}。</li>
     *   <li>业务用途：官网门户列表卡片及详情页渲染头像/半身照，由学校服务器或合法静态资源地址提供。</li>
     * </ul>
     */
    private String avatarUrl;

    /**
     * 官网展示状态编码。
     * <ul>
     *   <li>对应数据库列：{@code doupi_cms_teacher.status}，类型 {@code CHAR(1) DEFAULT '0'}。</li>
     *   <li>字典 / 枚举约定值：
     *     <ul>
     *       <li>{@code "0"}：显示（官网公开可见；新增为空时 {@code insertTeacher} 通过 {@code coalesce(#{status}, '0')} 默认写入此值）</li>
     *       <li>{@code "1"}：隐藏（仅管理后台可见，官网公开接口自动过滤不展示）</li>
     *     </ul>
     *   </li>
     *   <li>查询安全：公开接口 {@code CmsPublicController#getTeachers} 会强制覆盖为 {@code "0"}，防止游客越权查询已隐藏名师。</li>
     *   <li>Excel 导出：标注 {@code @Excel(name = "状态", readConverterExp = "0=显示,1=隐藏")}，导出时自动将编码转为中文文本。</li>
     * </ul>
     */
    @Excel(name = "状态", readConverterExp = "0=显示,1=隐藏")
    private String status;

    /**
     * 展示排序号（升序排列，数值越小展示越靠前）。
     * <ul>
     *   <li>对应数据库列：{@code doupi_cms_teacher.sort_order}，类型 {@code INT DEFAULT 0}。</li>
     *   <li>排序规则：{@code CmsTeacherMapper.xml#selectTeacherList} 固定按 {@code order by sort_order asc, teacher_id asc} 排序。</li>
     *   <li>兜底规则：新增为 {@code null} 时 {@code insertTeacher} 通过 {@code coalesce(#{sortOrder}, 0)} 默认写入 0。</li>
     * </ul>
     */
    private Integer sortOrder;

    /**
     * 获取名师主键 ID。
     *
     * <p><b>业务逻辑：</b>直接返回当前实例持有的 {@link #teacherId} 字段值。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无（不涉及 {@code @Transactional}、{@code @PreAuthorize} 或 {@code @Validated}，相关控制由上游 Controller/Service 负责）。</p>
     * <p><b>边界与异常处理：</b>实体新建尚未落库时可能返回 {@code null}；本方法不抛异常、无内部状态变更，多线程只读安全。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>Jackson JSON 序列化器（响应 {@code CmsPortalController#listTeacher}/{@code getTeacher} 与
     *       {@code CmsPublicController#getTeachers}）；MyBatis 参数绑定器（{@code CmsTeacherMapper#updateTeacher} 读取 {@code #{teacherId}}）。</li>
     *   <li><b>内部依赖：</b>无（仅读取私有成员字段 {@link #teacherId}）。</li>
     *   <li><b>下游交互：</b>对应数据表 {@code doupi_cms_teacher.teacher_id} 列，用于 {@code UPDATE ... WHERE teacher_id = #{teacherId}} 定位记录。</li>
     *   <li><b>返回流向：</b>序列化为 JSON 的 {@code teacherId} 字段返回前端，或作为 MyBatis 更新条件定位主键行。</li>
     * </ul>
     *
     * @return 名师主键 ID（未持久化或未赋值时为 {@code null}）
     */
    public Long getTeacherId() { return teacherId; }

    /**
     * 设置名师主键 ID。
     *
     * <p><b>业务逻辑：</b>将传入的主键 ID 赋值给 {@link #teacherId} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无（纯实体属性写入，不做非空或正数校验）。</p>
     * <p><b>边界与异常处理：</b>允许传入 {@code null}；新增入库后 MyBatis 会通过自增主键回填机制覆盖此值；不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>Jackson 反序列化器（绑定 {@code PUT /cms/teacher} 请求体）；MyBatis 结果映射器
     *       （{@code CmsTeacherResult} 填充查询结果）及主键回填器（{@code CmsTeacherMapper.xml#insertTeacher} {@code keyProperty="teacherId"}）。</li>
     *   <li><b>内部依赖：</b>无（直接写入私有成员字段 {@link #teacherId}）。</li>
     *   <li><b>下游交互：</b>接收数据库 {@code doupi_cms_teacher.teacher_id} 自增主键值或查询结果列值。</li>
     *   <li><b>返回流向：</b>无返回值，状态保存在当前 {@link CmsTeacher} 实例中供后续业务或序列化读取。</li>
     * </ul>
     *
     * @param teacherId 名师主键 ID，对应 {@code doupi_cms_teacher.teacher_id}，更新场景下通常需为有效正整数
     */
    public void setTeacherId(Long teacherId) { this.teacherId = teacherId; }

    /**
     * 获取 URL 别名 / 业务唯一标识。
     *
     * <p><b>业务逻辑：</b>直接返回当前实例持有的 {@link #slug} 字段值。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无。</p>
     * <p><b>边界与异常处理：</b>未设置时返回 {@code null}，新增落库阶段由 Mapper SQL 使用 {@code coalesce(#{slug}, concat('t-', uuid_short()))} 兜底；不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>MyBatis 参数绑定器（{@code CmsTeacherMapper#insertTeacher}、{@code updateTeacher} 读取 {@code #{slug}}）；
     *       Jackson JSON 序列化器（{@code CmsPortalController} / {@code CmsPublicController} 接口响应输出）。</li>
     *   <li><b>内部依赖：</b>无（仅读取 {@link #slug}）。</li>
     *   <li><b>下游交互：</b>写入或更新数据库列 {@code doupi_cms_teacher.slug}（受唯一索引 {@code uk_slug} 约束）。</li>
     *   <li><b>返回流向：</b>作为 JSON 字段 {@code slug} 输出至管理后台或官网门户用于路由标识，或绑定至写操作 SQL。</li>
     * </ul>
     *
     * @return URL 别名字符串（长度约束 <= 64，未设置时为 {@code null}）
     */
    public String getSlug() { return slug; }

    /**
     * 设置 URL 别名 / 业务唯一标识。
     *
     * <p><b>业务逻辑：</b>将传入的 URL 别名写入 {@link #slug} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无（唯一性由数据库唯一索引 {@code uk_slug} 保障）。</p>
     * <p><b>边界与异常处理：</b>允许传入 {@code null} 或空串；更新时空串会被 {@code updateTeacher} 中的 {@code slug != null and slug != ''} 忽略；不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>Jackson 反序列化器（{@code POST/PUT /cms/teacher}）；MyBatis {@code CmsTeacherResult} 反射填充。</li>
     *   <li><b>内部依赖：</b>无（直接写入 {@link #slug}）。</li>
     *   <li><b>下游交互：</b>映射数据库列 {@code doupi_cms_teacher.slug}。</li>
     *   <li><b>返回流向：</b>无返回值，状态保存在当前实例中。</li>
     * </ul>
     *
     * @param slug URL 别名，对应 {@code doupi_cms_teacher.slug}（建议小写字母与短横线组合，最大 64 字符）
     */
    public void setSlug(String slug) { this.slug = slug; }

    /**
     * 获取教师姓名。
     *
     * <p><b>业务逻辑：</b>直接返回当前实例持有的 {@link #name} 字段值。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无。</p>
     * <p><b>边界与异常处理：</b>查询条件对象中未传姓名时返回 {@code null}，列表查询 SQL 将跳过姓名模糊过滤；不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>MyBatis 参数绑定器（{@code selectTeacherList} 模糊查询、{@code insertTeacher}、{@code updateTeacher}）；
     *       Jackson JSON 序列化器；公共导出工具 {@code ExcelUtil}（读取 {@code @Excel(name = "教师姓名")} 字段）。</li>
     *   <li><b>内部依赖：</b>无（仅读取 {@link #name}）。</li>
     *   <li><b>下游交互：</b>对应数据库列 {@code doupi_cms_teacher.name}。</li>
     *   <li><b>返回流向：</b>输出到接口 JSON 响应、Excel 单元格或参与 SQL 条件/写入绑定。</li>
     * </ul>
     *
     * @return 教师姓名字符串（未设置时为 {@code null}）
     */
    public String getName() { return name; }

    /**
     * 设置教师姓名。
     *
     * <p><b>业务逻辑：</b>将传入的教师姓名赋值给 {@link #name} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无（数据库列 {@code name} 为 {@code NOT NULL}，新增时若传入 {@code null} 将在落库阶段触发数据库非空约束异常）。</p>
     * <p><b>边界与异常处理：</b>允许传入 {@code null} 或空串；更新时若为空串会被动态 SQL 忽略；不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>Spring MVC 请求参数绑定器（{@code GET /cms/teacher/list}、{@code GET /api/public/v1/cms/teachers}）；
     *       Jackson 反序列化器（{@code POST/PUT /cms/teacher}）；MyBatis {@code CmsTeacherResult} 结果映射。</li>
     *   <li><b>内部依赖：</b>无（直接写入 {@link #name}）。</li>
     *   <li><b>下游交互：</b>映射数据库列 {@code doupi_cms_teacher.name}。</li>
     *   <li><b>返回流向：</b>无返回值，供后续查询过滤或持久化使用。</li>
     * </ul>
     *
     * @param name 教师姓名，对应 {@code doupi_cms_teacher.name}（最大 64 字符）
     */
    public void setName(String name) { this.name = name; }

    /**
     * 获取任教学科。
     *
     * <p><b>业务逻辑：</b>直接返回当前实例持有的 {@link #subject} 字段值。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无。</p>
     * <p><b>边界与异常处理：</b>为 {@code null} 或空串时，{@code selectTeacherList} 不拼接学科过滤条件；不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>MyBatis 参数绑定器（{@code selectTeacherList} 精确筛选、{@code insertTeacher}、{@code updateTeacher}）；
     *       Jackson JSON 序列化器；{@code ExcelUtil} 报表导出。</li>
     *   <li><b>内部依赖：</b>无（仅读取 {@link #subject}）。</li>
     *   <li><b>下游交互：</b>对应数据库列 {@code doupi_cms_teacher.subject}。</li>
     *   <li><b>返回流向：</b>返回给前端界面展示学科标签、导出 Excel 或绑定至 SQL 语句。</li>
     * </ul>
     *
     * @return 任教学科名称（如“语文”“数学”，未设置时为 {@code null}）
     */
    public String getSubject() { return subject; }

    /**
     * 设置任教学科。
     *
     * <p><b>业务逻辑：</b>将传入的任教学科写入 {@link #subject} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无（数据库列 {@code subject} 为 {@code NOT NULL}，新增需保证非空）。</p>
     * <p><b>边界与异常处理：</b>允许 {@code null} 或空串；更新场景为空串时不更新原值；不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>Spring MVC 查询参数绑定（{@code /cms/teacher/list}、{@code /api/public/v1/cms/teachers}）；
     *       Jackson 反序列化（{@code POST/PUT /cms/teacher}）；MyBatis {@code CmsTeacherResult} 反射填充。</li>
     *   <li><b>内部依赖：</b>无（直接写入 {@link #subject}）。</li>
     *   <li><b>下游交互：</b>映射数据库列 {@code doupi_cms_teacher.subject}。</li>
     *   <li><b>返回流向：</b>无返回值，状态保存在当前实例中。</li>
     * </ul>
     *
     * @param subject 任教学科，对应 {@code doupi_cms_teacher.subject}（最大 32 字符）
     */
    public void setSubject(String subject) { this.subject = subject; }

    /**
     * 获取职级头衔。
     *
     * <p><b>业务逻辑：</b>直接返回当前实例持有的 {@link #title} 字段值。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无。</p>
     * <p><b>边界与异常处理：</b>未设置时返回 {@code null}；本字段不参与 {@code selectTeacherList} 过滤；不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>MyBatis 参数绑定器（{@code insertTeacher}、{@code updateTeacher}）；
     *       Jackson JSON 序列化器；{@code ExcelUtil}（读取 {@code @Excel(name = "职级头衔")}）。</li>
     *   <li><b>内部依赖：</b>无（仅读取 {@link #title}）。</li>
     *   <li><b>下游交互：</b>对应数据库列 {@code doupi_cms_teacher.title}。</li>
     *   <li><b>返回流向：</b>用于官网及后台展示教师头衔、导出报表或写入数据库。</li>
     * </ul>
     *
     * @return 职级头衔字符串（如“副校长”“化学特级教师”，未设置时为 {@code null}）
     */
    public String getTitle() { return title; }

    /**
     * 设置职级头衔。
     *
     * <p><b>业务逻辑：</b>将传入的职级头衔赋值给 {@link #title} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无（数据库列 {@code title} 为 {@code NOT NULL}，新增需保证非空）。</p>
     * <p><b>边界与异常处理：</b>允许 {@code null} 或空串；更新时若为 {@code null} 或空串，{@code updateTeacher} 会跳过此列更新；不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>Jackson 反序列化（{@code POST/PUT /cms/teacher}）；MyBatis {@code CmsTeacherResult} 反射填充。</li>
     *   <li><b>内部依赖：</b>无（直接写入 {@link #title}）。</li>
     *   <li><b>下游交互：</b>映射数据库列 {@code doupi_cms_teacher.title}。</li>
     *   <li><b>返回流向：</b>无返回值，状态保存在当前实例中。</li>
     * </ul>
     *
     * @param title 职级头衔，对应 {@code doupi_cms_teacher.title}（最大 64 字符）
     */
    public void setTitle(String title) { this.title = title; }

    /**
     * 获取名师类别编码。
     *
     * <p><b>业务逻辑：</b>直接返回当前实例持有的 {@link #category} 字段值。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无。</p>
     * <p><b>边界与异常处理：</b>为 {@code null} 时，{@code insertTeacher} 默认兜底为 {@code 'special'}，{@code selectTeacherList} 跳过类别筛选；不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>MyBatis 参数绑定器（{@code selectTeacherList}、{@code insertTeacher}、{@code updateTeacher}）；
     *       Jackson JSON 序列化器（{@code CmsPortalController} / {@code CmsPublicController}）。</li>
     *   <li><b>内部依赖：</b>无（仅读取 {@link #category}）。</li>
     *   <li><b>下游交互：</b>对应数据库列 {@code doupi_cms_teacher.category}。</li>
     *   <li><b>返回流向：</b>用于前端名师分类展示/Tab 归类，或参与数据库筛选与读写。</li>
     * </ul>
     *
     * @return 类别编码（{@code principal}-校级领导 / {@code special}-特级教师 / {@code backbone}-骨干教师，未设置时为 {@code null}）
     */
    public String getCategory() { return category; }

    /**
     * 设置名师类别编码。
     *
     * <p><b>业务逻辑：</b>将传入的类别编码赋值给 {@link #category} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无（本方法不做枚举合法性校验）。</p>
     * <p><b>边界与异常处理：</b>允许传入 {@code null}；注意 {@code updateTeacher} 仅判断 {@code category != null}，若传入空串会直接覆盖列值；不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>Spring MVC 请求参数绑定（{@code GET /cms/teacher/list}、{@code GET /api/public/v1/cms/teachers}）；
     *       Jackson 反序列化（{@code POST/PUT /cms/teacher}）；MyBatis {@code CmsTeacherResult} 反射填充。</li>
     *   <li><b>内部依赖：</b>无（直接写入 {@link #category}）。</li>
     *   <li><b>下游交互：</b>映射数据库列 {@code doupi_cms_teacher.category}。</li>
     *   <li><b>返回流向：</b>无返回值，状态保存在当前实例中。</li>
     * </ul>
     *
     * @param category 类别编码（约定取值：{@code principal} / {@code special} / {@code backbone}，最大 32 字符）
     */
    public void setCategory(String category) { this.category = category; }

    /**
     * 获取所属师资群组编码。
     *
     * <p><b>业务逻辑：</b>直接返回当前实例持有的 {@link #groupName} 字段值。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无。</p>
     * <p><b>边界与异常处理：</b>为 {@code null} 时，{@code insertTeacher} 兜底为 {@code 'faculty'}，{@code selectTeacherList} 跳过群组筛选；不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>MyBatis 参数绑定器（{@code selectTeacherList}、{@code insertTeacher}、{@code updateTeacher}）；
     *       Jackson JSON 序列化器（{@code CmsPortalController} / {@code CmsPublicController}）。</li>
     *   <li><b>内部依赖：</b>无（仅读取 {@link #groupName}）。</li>
     *   <li><b>下游交互：</b>对应数据库列 {@code doupi_cms_teacher.group_name}。</li>
     *   <li><b>返回流向：</b>供官网门户区分“管理层”与“学科名师”展区，或作为 SQL 筛选/写入参数。</li>
     * </ul>
     *
     * @return 群组编码（{@code management}-管理层 / {@code faculty}-学科名师，未设置时为 {@code null}）
     */
    public String getGroupName() { return groupName; }

    /**
     * 设置所属师资群组编码。
     *
     * <p><b>业务逻辑：</b>将传入的群组编码赋值给 {@link #groupName} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无。</p>
     * <p><b>边界与异常处理：</b>允许 {@code null}；更新时 {@code updateTeacher} 仅判断 {@code groupName != null}；不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>Spring MVC 请求参数绑定（{@code /cms/teacher/list}、{@code /api/public/v1/cms/teachers}）；
     *       Jackson 反序列化（{@code POST/PUT /cms/teacher}）；MyBatis {@code CmsTeacherResult} 反射填充。</li>
     *   <li><b>内部依赖：</b>无（直接写入 {@link #groupName}）。</li>
     *   <li><b>下游交互：</b>映射数据库列 {@code doupi_cms_teacher.group_name}。</li>
     *   <li><b>返回流向：</b>无返回值，状态保存在当前实例中。</li>
     * </ul>
     *
     * @param groupName 群组编码（约定取值：{@code management} / {@code faculty}，最大 32 字符）
     */
    public void setGroupName(String groupName) { this.groupName = groupName; }

    /**
     * 获取荣誉标签字符串。
     *
     * <p><b>业务逻辑：</b>直接返回当前实例持有的 {@link #tags} 字段值（多个标签以英文逗号分隔）。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无。</p>
     * <p><b>边界与异常处理：</b>可能返回 {@code null} 或空串 {@code ""}，前端拆分标签数组前应做好空值过滤；新增为 {@code null} 时 SQL 自动转为 {@code ''}；不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>MyBatis 参数绑定器（{@code insertTeacher}、{@code updateTeacher}）；
     *       Jackson JSON 序列化器（接口响应输出）。</li>
     *   <li><b>内部依赖：</b>无（仅读取 {@link #tags}）。</li>
     *   <li><b>下游交互：</b>对应数据库列 {@code doupi_cms_teacher.tags}。</li>
     *   <li><b>返回流向：</b>输出至官网/后台界面渲染荣誉徽章标签，或写入数据库表。</li>
     * </ul>
     *
     * @return 荣誉标签字符串（英文逗号分隔，最大 255 字符，未设置时为 {@code null}）
     */
    public String getTags() { return tags; }

    /**
     * 设置荣誉标签字符串。
     *
     * <p><b>业务逻辑：</b>将传入的荣誉标签字符串赋值给 {@link #tags} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无。</p>
     * <p><b>边界与异常处理：</b>允许传入 {@code null} 或空串（更新时传入空串可清空已有标签）；不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>Jackson 反序列化（{@code POST/PUT /cms/teacher}）；MyBatis {@code CmsTeacherResult} 反射填充。</li>
     *   <li><b>内部依赖：</b>无（直接写入 {@link #tags}）。</li>
     *   <li><b>下游交互：</b>映射数据库列 {@code doupi_cms_teacher.tags}。</li>
     *   <li><b>返回流向：</b>无返回值，状态保存在当前实例中。</li>
     * </ul>
     *
     * @param tags 荣誉标签字符串（多个标签使用英文逗号分隔，最大 255 字符）
     */
    public void setTags(String tags) { this.tags = tags; }

    /**
     * 获取生平履历与名校背景介绍。
     *
     * <p><b>业务逻辑：</b>直接返回当前实例持有的 {@link #bio} 长文本简介。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无。</p>
     * <p><b>边界与异常处理：</b>未填写时返回 {@code null}；该字段类型为数据库 {@code TEXT}，无严格 255 字符上限；不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>MyBatis 参数绑定器（{@code insertTeacher}、{@code updateTeacher}）；
     *       Jackson JSON 序列化器（{@code CmsPortalController} / {@code CmsPublicController}）。</li>
     *   <li><b>内部依赖：</b>无（仅读取 {@link #bio}）。</li>
     *   <li><b>下游交互：</b>对应数据库列 {@code doupi_cms_teacher.bio}。</li>
     *   <li><b>返回流向：</b>传递至前端用于名师详情介绍展示或后台表单回显。</li>
     * </ul>
     *
     * @return 生平履历与背景介绍文本（未设置时为 {@code null}）
     */
    public String getBio() { return bio; }

    /**
     * 设置生平履历与名校背景介绍。
     *
     * <p><b>业务逻辑：</b>将传入的个人履历文本写入 {@link #bio} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无。</p>
     * <p><b>边界与异常处理：</b>允许传入 {@code null} 或空串（更新时传入空串可清空履历）；不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>Jackson 反序列化（{@code POST/PUT /cms/teacher}）；MyBatis {@code CmsTeacherResult} 反射填充。</li>
     *   <li><b>内部依赖：</b>无（直接写入 {@link #bio}）。</li>
     *   <li><b>下游交互：</b>映射数据库列 {@code doupi_cms_teacher.bio}。</li>
     *   <li><b>返回流向：</b>无返回值，状态保存在当前实例中。</li>
     * </ul>
     *
     * @param bio 生平履历与名校背景介绍文本，对应 {@code doupi_cms_teacher.bio}（TEXT）
     */
    public void setBio(String bio) { this.bio = bio; }

    /**
     * 获取治学格言 / 名言金句。
     *
     * <p><b>业务逻辑：</b>直接返回当前实例持有的 {@link #quote} 字段值。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无。</p>
     * <p><b>边界与异常处理：</b>未设置时返回 {@code null}；不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>MyBatis 参数绑定器（{@code insertTeacher}、{@code updateTeacher}）；
     *       Jackson JSON 序列化器（接口响应输出）。</li>
     *   <li><b>内部依赖：</b>无（仅读取 {@link #quote}）。</li>
     *   <li><b>下游交互：</b>对应数据库列 {@code doupi_cms_teacher.quote}。</li>
     *   <li><b>返回流向：</b>输出给官网前端名师卡片/详情页展示，或写入数据库。</li>
     * </ul>
     *
     * @return 治学格言字符串（最大 255 字符，未设置时为 {@code null}）
     */
    public String getQuote() { return quote; }

    /**
     * 设置治学格言 / 名言金句。
     *
     * <p><b>业务逻辑：</b>将传入的格言金句赋值给 {@link #quote} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无。</p>
     * <p><b>边界与异常处理：</b>允许传入 {@code null} 或空串；更新时非 {@code null} 即覆盖原值；不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>Jackson 反序列化（{@code POST/PUT /cms/teacher}）；MyBatis {@code CmsTeacherResult} 反射填充。</li>
     *   <li><b>内部依赖：</b>无（直接写入 {@link #quote}）。</li>
     *   <li><b>下游交互：</b>映射数据库列 {@code doupi_cms_teacher.quote}。</li>
     *   <li><b>返回流向：</b>无返回值，状态保存在当前实例中。</li>
     * </ul>
     *
     * @param quote 治学格言 / 名言金句，对应 {@code doupi_cms_teacher.quote}（最大 255 字符）
     */
    public void setQuote(String quote) { this.quote = quote; }

    /**
     * 获取教龄（单位：年）。
     *
     * <p><b>业务逻辑：</b>直接返回当前实例持有的 {@link #years} 整数值。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无。</p>
     * <p><b>边界与异常处理：</b>未赋值时返回 {@code null}（新增落库阶段由 SQL {@code coalesce(#{years}, 10)} 兜底为 10）；不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>MyBatis 参数绑定器（{@code insertTeacher}、{@code updateTeacher}）；
     *       Jackson JSON 序列化器；{@code ExcelUtil}（读取 {@code @Excel(name = "教龄(年)")}）。</li>
     *   <li><b>内部依赖：</b>无（仅读取 {@link #years}）。</li>
     *   <li><b>下游交互：</b>对应数据库列 {@code doupi_cms_teacher.years}。</li>
     *   <li><b>返回流向：</b>返回前端展示教学资历、导出至 Excel 或写入数据库。</li>
     * </ul>
     *
     * @return 教龄年数（整数，未设置时为 {@code null}）
     */
    public Integer getYears() { return years; }

    /**
     * 设置教龄（单位：年）。
     *
     * <p><b>业务逻辑：</b>将传入的教龄数值写入 {@link #years} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无（不做非负或范围校验，需由前端或业务调用方保证合理性）。</p>
     * <p><b>边界与异常处理：</b>允许传入 {@code null}（新增时由 SQL 默认填充 10，更新时跳过该列）；不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>Jackson 反序列化（{@code POST/PUT /cms/teacher}）；MyBatis {@code CmsTeacherResult} 反射填充。</li>
     *   <li><b>内部依赖：</b>无（直接写入 {@link #years}）。</li>
     *   <li><b>下游交互：</b>映射数据库列 {@code doupi_cms_teacher.years}。</li>
     *   <li><b>返回流向：</b>无返回值，状态保存在当前实例中。</li>
     * </ul>
     *
     * @param years 教龄（单位：年），对应 {@code doupi_cms_teacher.years}（建议非负整数）
     */
    public void setYears(Integer years) { this.years = years; }

    /**
     * 获取突出战绩 / 标杆荣誉。
     *
     * <p><b>业务逻辑：</b>直接返回当前实例持有的 {@link #achievement} 字段值。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无。</p>
     * <p><b>边界与异常处理：</b>未设置时返回 {@code null}；不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>MyBatis 参数绑定器（{@code insertTeacher}、{@code updateTeacher}）；
     *       Jackson JSON 序列化器（{@code CmsPortalController} / {@code CmsPublicController}）。</li>
     *   <li><b>内部依赖：</b>无（仅读取 {@link #achievement}）。</li>
     *   <li><b>下游交互：</b>对应数据库列 {@code doupi_cms_teacher.achievement}。</li>
     *   <li><b>返回流向：</b>返回至官网前端展示名师代表性成就，或写入数据库。</li>
     * </ul>
     *
     * @return 突出战绩 / 标杆荣誉描述（最大 255 字符，未设置时为 {@code null}）
     */
    public String getAchievement() { return achievement; }

    /**
     * 设置突出战绩 / 标杆荣誉。
     *
     * <p><b>业务逻辑：</b>将传入的标杆荣誉文本写入 {@link #achievement} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无。</p>
     * <p><b>边界与异常处理：</b>允许传入 {@code null} 或空串；更新时非 {@code null} 即覆盖原值；不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>Jackson 反序列化（{@code POST/PUT /cms/teacher}）；MyBatis {@code CmsTeacherResult} 反射填充。</li>
     *   <li><b>内部依赖：</b>无（直接写入 {@link #achievement}）。</li>
     *   <li><b>下游交互：</b>映射数据库列 {@code doupi_cms_teacher.achievement}。</li>
     *   <li><b>返回流向：</b>无返回值，状态保存在当前实例中。</li>
     * </ul>
     *
     * @param achievement 突出战绩 / 标杆荣誉，对应 {@code doupi_cms_teacher.achievement}（最大 255 字符）
     */
    public void setAchievement(String achievement) { this.achievement = achievement; }

    /**
     * 获取名师正面肖像图 URL。
     *
     * <p><b>业务逻辑：</b>直接返回当前实例持有的 {@link #avatarUrl} 字段值。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无。</p>
     * <p><b>边界与异常处理：</b>未上传肖像图时可能返回 {@code null} 或空串 {@code ""}，前端展示需做好默认占位图兜底；不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>MyBatis 参数绑定器（{@code insertTeacher}、{@code updateTeacher}）；
     *       Jackson JSON 序列化器（{@code CmsPortalController} / {@code CmsPublicController}）。</li>
     *   <li><b>内部依赖：</b>无（仅读取 {@link #avatarUrl}）。</li>
     *   <li><b>下游交互：</b>对应数据库列 {@code doupi_cms_teacher.avatar_url}。</li>
     *   <li><b>返回流向：</b>输出给前端用于 {@code <img>} 头像渲染或管理后台图片预览回显。</li>
     * </ul>
     *
     * @return 肖像图 URL 字符串（最大 512 字符，未设置时为 {@code null}）
     */
    public String getAvatarUrl() { return avatarUrl; }

    /**
     * 设置名师正面肖像图 URL。
     *
     * <p><b>业务逻辑：</b>将传入的图片访问地址赋值给 {@link #avatarUrl} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无（不做 URL 格式或域名白名单校验）。</p>
     * <p><b>边界与异常处理：</b>允许传入 {@code null} 或空串（更新时传入空串可清空头像地址）；不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>Jackson 反序列化（{@code POST/PUT /cms/teacher}）；MyBatis {@code CmsTeacherResult} 反射填充。</li>
     *   <li><b>内部依赖：</b>无（直接写入 {@link #avatarUrl}）。</li>
     *   <li><b>下游交互：</b>映射数据库列 {@code doupi_cms_teacher.avatar_url}。</li>
     *   <li><b>返回流向：</b>无返回值，状态保存在当前实例中。</li>
     * </ul>
     *
     * @param avatarUrl 名师正面肖像图 URL，对应 {@code doupi_cms_teacher.avatar_url}（最大 512 字符）
     */
    public void setAvatarUrl(String avatarUrl) { this.avatarUrl = avatarUrl; }

    /**
     * 获取官网展示状态编码。
     *
     * <p><b>业务逻辑：</b>直接返回当前实例持有的 {@link #status} 字段值。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无。</p>
     * <p><b>边界与异常处理：</b>为 {@code null} 时，{@code insertTeacher} 默认兜底写入 {@code '0'}（显示），
     * {@code selectTeacherList} 在管理后台查询中不限制状态；不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>MyBatis 参数绑定器（{@code selectTeacherList}、{@code insertTeacher}、{@code updateTeacher}）；
     *       Jackson JSON 序列化器；{@code ExcelUtil}（结合 {@code readConverterExp = "0=显示,1=隐藏"} 转换为中文导出）。</li>
     *   <li><b>内部依赖：</b>无（仅读取 {@link #status}）。</li>
     *   <li><b>下游交互：</b>对应数据库列 {@code doupi_cms_teacher.status}。</li>
     *   <li><b>返回流向：</b>控制官网是否展示以及后台列表状态开关回显，并参与 SQL 条件/写入绑定。</li>
     * </ul>
     *
     * @return 状态编码（{@code "0"}-显示，{@code "1"}-隐藏，未设置时为 {@code null}）
     */
    public String getStatus() { return status; }

    /**
     * 设置官网展示状态编码。
     *
     * <p><b>业务逻辑：</b>将传入的展示状态编码赋值给 {@link #status} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无（公开访问的数据范围约束由 {@code CmsPublicController#getTeachers} 显式调用本方法强制设为 {@code "0"} 实现）。</p>
     * <p><b>边界与异常处理：</b>允许传入 {@code null}（新增时由 SQL 兜底为 {@code '0'}，更新时跳过此列）；传入超过 1 字符的值将在写入 {@code CHAR(1)} 列时触发数据库长度异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>{@code CmsPublicController#getTeachers}（{@code GET /api/public/v1/cms/teachers} 显式调用 {@code teacher.setStatus("0")}）；
     *       Spring MVC 参数绑定（{@code GET /cms/teacher/list}）；Jackson 反序列化（{@code POST/PUT /cms/teacher}）；
     *       MyBatis {@code CmsTeacherResult} 反射填充。</li>
     *   <li><b>内部依赖：</b>无（直接写入 {@link #status}）。</li>
     *   <li><b>下游交互：</b>映射数据库列 {@code doupi_cms_teacher.status}，在公开查询中作为 {@code status = '0'} 过滤条件。</li>
     *   <li><b>返回流向：</b>无返回值，状态保存在当前实例中，直接影响后续 {@code selectTeacherList} 查询范围或更新结果。</li>
     * </ul>
     *
     * @param status 状态编码（{@code "0"}-显示，{@code "1"}-隐藏，对应 {@code doupi_cms_teacher.status}）
     */
    public void setStatus(String status) { this.status = status; }

    /**
     * 获取展示排序号。
     *
     * <p><b>业务逻辑：</b>直接返回当前实例持有的 {@link #sortOrder} 整数值。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无。</p>
     * <p><b>边界与异常处理：</b>未设置时返回 {@code null}（新增入库由 {@code coalesce(#{sortOrder}, 0)} 兜底为 0）；不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>MyBatis 参数绑定器（{@code insertTeacher}、{@code updateTeacher}）；
     *       Jackson JSON 序列化器（{@code CmsPortalController} / {@code CmsPublicController}）。</li>
     *   <li><b>内部依赖：</b>无（仅读取 {@link #sortOrder}）。</li>
     *   <li><b>下游交互：</b>对应数据库列 {@code doupi_cms_teacher.sort_order}（列表查询按 {@code sort_order asc, teacher_id asc} 排序）。</li>
     *   <li><b>返回流向：</b>输出给管理后台编辑排序值或写入数据库。</li>
     * </ul>
     *
     * @return 排序号（升序，数值越小越靠前，未设置时为 {@code null}）
     */
    public Integer getSortOrder() { return sortOrder; }

    /**
     * 设置展示排序号。
     *
     * <p><b>业务逻辑：</b>将传入的排序号写入 {@link #sortOrder} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无。</p>
     * <p><b>边界与异常处理：</b>允许传入 {@code null}（新增默认落库为 0，更新时跳过此列）；允许负数或 0；不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>Jackson 反序列化（{@code POST/PUT /cms/teacher}）；MyBatis {@code CmsTeacherResult} 反射填充。</li>
     *   <li><b>内部依赖：</b>无（直接写入 {@link #sortOrder}）。</li>
     *   <li><b>下游交互：</b>映射数据库列 {@code doupi_cms_teacher.sort_order}。</li>
     *   <li><b>返回流向：</b>无返回值，状态保存在当前实例中。</li>
     * </ul>
     *
     * @param sortOrder 排序号（数值越小展示顺序越靠前，对应 {@code doupi_cms_teacher.sort_order}）
     */
    public void setSortOrder(Integer sortOrder) { this.sortOrder = sortOrder; }
}
