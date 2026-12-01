package com.doupi.edu.service.impl;

import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.doupi.common.exception.ServiceException;
import com.doupi.common.utils.DateUtils;
import com.doupi.common.utils.StringUtils;
import com.doupi.edu.domain.EduCelebration;
import com.doupi.edu.mapper.EduCelebrationMapper;
import com.doupi.edu.service.IEduCelebrationService;

/**
 * 提分喜报（提分光荣榜）Service 业务层实现类。
 *
 * <p><b>所属模块：</b>{@code doupi-edu}（教务管理模块）</p>
 * <p><b>所属分层：</b>ServiceImpl（业务逻辑实现层），实现 {@link IEduCelebrationService} 接口。</p>
 *
 * <p><b>核心职责与整体功能定位：</b><br>
 * 承担校园「提分光荣榜 / 提分喜报」的核心业务逻辑处理，涵盖喜报记录的条件检索与单条读取、
 * 单条新增/修改时的姓名自动脱敏、提分差值自动计算与荣誉标签自动推导、批量/单条物理删除、
 * 全表截断清空、按届别批次分组与高分段分布的聚合统计，以及基于 Apache POI 的智能 Excel 提分成绩单解析入库。</p>
 *
 * <p><b>依赖的核心组件 / 工具 / 第三方库：</b></p>
 * <ul>
 *   <li>{@link EduCelebrationMapper}：数据访问层接口，映射 {@code EduCelebrationMapper.xml} 完成 {@code edu_celebration} 表的增删改查、批次分组与聚合统计。</li>
 *   <li>Apache POI（{@link WorkbookFactory}、{@link Workbook}、{@link Sheet}、{@link Row}、{@link Cell}）：负责兼容解析 {@code .xls}/{@code .xlsx} 格式的成绩单工作簿。</li>
 *   <li>平台公共组件：{@link StringUtils}（判空校验）、{@link DateUtils}（统一时间获取）、{@link ServiceException}（业务异常封装与前端可展示提示传递）。</li>
 *   <li>SLF4J {@link Logger}：记录 Excel 逐行解析入库过程中的异常明细日志。</li>
 *   <li>Spring Framework：{@link Service} 注册业务 Bean，{@link Autowired} 注入持久层依赖。</li>
 * </ul>
 *
 * <p><b>业务定位与适用场景：</b><br>
 * 服务于学校教务与行政人员录入、导入及维护高考/调考/月考提分成绩喜报；
 * 同时通过姓名首尾脱敏（如 {@code 张*三}）与成绩标签分级（如 {@code 稳录清北}、{@code C9名校}、{@code 逆袭百分子}）
 * 支撑校园数据大屏（{@code /screen/celebration/**}）的荣誉滚动展示与各届别考情横向对比。</p>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code com.doupi.web.controller.edu.EduCelebrationController}（{@code /edu/celebration/**}）：管理后台分页查询、全量查询、统计汇总、批次列表、详情、新增、修改、批量删除、清空表数据、Excel 导入及导出接口。</li>
 *       <li>{@code com.doupi.web.controller.screen.DoupiScreenController}（{@code /screen/celebration/list}、{@code /summary}、{@code /batches}）：免登录校园提分光荣榜大屏滚动展示、KPI 统计及考试批次切换接口。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖关系：</b>
 *     <ul>
 *       <li>持久层接口：{@link EduCelebrationMapper}（对应 XML：{@code doupi-edu/src/main/resources/mapper/edu/EduCelebrationMapper.xml}）。</li>
 *       <li>领域实体：{@link EduCelebration}。</li>
 *       <li>数据库表：MySQL 表 {@code edu_celebration}（物理 CRUD、{@code truncate table} 及分组/分段统计）。</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * @author doupi
 */
@Service
public class EduCelebrationServiceImpl implements IEduCelebrationService 
{
    /** SLF4J 日志记录器，主要用于在 Excel 批量导入逐行入库失败时记录错误行号、学生姓名与异常堆栈 */
    private static final Logger log = LoggerFactory.getLogger(EduCelebrationServiceImpl.class);

    /** 提分喜报 Mapper 数据访问接口，负责操作 MySQL 表 edu_celebration */
    @Autowired
    private EduCelebrationMapper celebrationMapper;

    /**
     * 根据主键 ID 查询单条提分喜报详细信息。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>直接透传主键 {@code celebrationId} 至 {@link EduCelebrationMapper#selectEduCelebrationById(Long)}。</li>
     *   <li>查询并返回包含真实姓名、脱敏姓名、选科、前后成绩、批次及审计字段的完整实体。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单条只读主键查询）。</li>
     *   <li>权限校验：Service 层不标注权限注解，由上游 {@code EduCelebrationController#getInfo} 通过 {@code @PreAuthorize("@ss.hasPermi('edu:celebration:list')")} 校验。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 校验。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>当 {@code celebrationId} 为 {@code null} 或数据库中无对应记录时，返回 {@code null}，不抛出异常。</li>
     *   <li>底层数据库连接或 SQL 异常将以 {@code DataAccessException} 形式向上传播至全局异常处理器。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/celebration/{celebrationId}}（{@code EduCelebrationController#getInfo}）→ 本方法。</li>
     *   <li>内部依赖：无其他内部方法或工具调用。</li>
     *   <li>下游交互：{@link EduCelebrationMapper#selectEduCelebrationById(Long)} → MySQL 表 {@code edu_celebration}。</li>
     *   <li>返回流向：返回 {@link EduCelebration} 给 Controller 封装为 {@code AjaxResult}，供前端编辑弹窗回显表单数据。</li>
     * </ul>
     *
     * @param celebrationId 提分喜报主键 ID（对应 {@code edu_celebration.celebration_id}）
     * @return 匹配的 {@link EduCelebration} 实体对象；记录不存在或入参为 {@code null} 时返回 {@code null}
     */
    @Override
    public EduCelebration selectEduCelebrationById(Long celebrationId)
    {
        return celebrationMapper.selectEduCelebrationById(celebrationId);
    }

    /**
     * 按动态条件查询提分喜报列表（默认按提分降序、排序权重升序、主键倒序输出）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>将封装过滤条件的 {@link EduCelebration} 透传至 {@link EduCelebrationMapper#selectEduCelebrationList(EduCelebration)}。</li>
     *   <li>Mapper XML 动态拼接姓名/脱敏名模糊匹配、选科模糊匹配、批次模糊匹配、状态精确匹配与荣誉标签精确匹配，并执行排序查询。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（只读查询）。</li>
     *   <li>权限校验：Service 层无权限注解；管理端 {@code /edu/celebration/list} 与 {@code /export} 由 {@code @PreAuthorize} 控制，大屏端 {@code /screen/celebration/list} 为免登录公开查询且在 Controller 强行覆写 {@code status="0"}。</li>
     *   <li>参数校验：无 Bean Validation 校验注解。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>若上游 {@code EduCelebrationController#list} 在调用前启动了 {@code startPage()}，PageHelper 拦截器会自动为本查询注入分页与 count 统计；大屏与导出路径则直接返回全量集合。</li>
     *   <li>若入参为 {@code null} 或所有筛选字段均为空，XML 动态 SQL 返回全表数据；无匹配记录时返回空集合 {@code List}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code GET /edu/celebration/list}（{@code EduCelebrationController#list}）</li>
     *       <li>{@code GET /edu/celebration/all}（{@code EduCelebrationController#all}）</li>
     *       <li>{@code POST /edu/celebration/export}（{@code EduCelebrationController#export}）</li>
     *       <li>{@code GET /screen/celebration/list}（{@code DoupiScreenController#getCelebrationList}）</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：无额外内部处理逻辑。</li>
     *   <li>下游交互：{@link EduCelebrationMapper#selectEduCelebrationList(EduCelebration)} → MySQL 表 {@code edu_celebration}。</li>
     *   <li>返回流向：返回 {@code List<EduCelebration>} 至各 Controller，分别用于管理表格分页渲染、Excel 导出或大屏全屏滚动展示。</li>
     * </ul>
     *
     * @param eduCelebration 查询过滤条件对象（可为 {@code null}），支持 {@code studentName}、{@code subject}、{@code batchTitle}、{@code status}、{@code tag} 筛选
     * @return 符合条件的 {@link EduCelebration} 集合；无数据时返回空列表
     */
    @Override
    public List<EduCelebration> selectEduCelebrationList(EduCelebration eduCelebration)
    {
        return celebrationMapper.selectEduCelebrationList(eduCelebration);
    }

    /**
     * 新增单条提分喜报记录（入库前自动补全脱敏姓名、提分差值、荣誉标签与创建时间）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>脱敏姓名补全：当调用方未显式填写 {@code maskedName} 且 {@code studentName} 非空时，调用 {@link #maskName(String)} 生成首尾保留的脱敏显示名。</li>
     *   <li>提分差值计算：当 {@code upgradeScore} 为 {@code null} 且 {@code afterScore} 与 {@code beforeScore} 均非空时，自动计算 {@code afterScore.subtract(beforeScore)}。</li>
     *   <li>荣誉标签推导：当 {@code tag} 为空时，结合 {@code afterScore} 与 {@code upgradeScore} 调用 {@link #computeTag(BigDecimal, BigDecimal)} 计算分级勋章文案。</li>
     *   <li>填充服务端当前时间 {@code createTime} 并调用 {@link EduCelebrationMapper#insertEduCelebration(EduCelebration)} 落库且回填自增主键。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单表 {@code INSERT} 语句依赖数据库单语句原子性）。</li>
     *   <li>权限校验：Service 层无权限注解，由 {@code EduCelebrationController#add} 校验 {@code edu:celebration:add} 或 {@code edu:celebration:list} 权限。</li>
     *   <li>参数校验：无 {@code @Validated} 注解；脱敏、算分与标签逻辑均具备空值保护。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>若调用方显式传入了自定义 {@code maskedName}、{@code upgradeScore} 或 {@code tag}，本方法予以保留而不覆盖（与 {@link #updateEduCelebration} 中姓名必重算脱敏名的策略略有差异）。</li>
     *   <li>若入参为 {@code null} 会触发 {@code NullPointerException}；若数据库字段约束不满足（如必填列缺失或超长）将抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/celebration}（{@code EduCelebrationController#add}，Controller 预先写入 {@code createBy}）→ 本方法。</li>
     *   <li>内部依赖：{@link #maskName(String)}、{@link #computeTag(BigDecimal, BigDecimal)}、{@link StringUtils#isEmpty(String)}、{@link StringUtils#isNotEmpty(String)}、{@link DateUtils#getNowDate()}。</li>
     *   <li>下游交互：{@link EduCelebrationMapper#insertEduCelebration(EduCelebration)} → MySQL 表 {@code edu_celebration}。</li>
     *   <li>返回流向：返回插入受影响行数（成功为 {@code 1}）给 Controller，经 {@code toAjax(rows)} 包装为 {@code AjaxResult} 响应前端。</li>
     * </ul>
     *
     * @param eduCelebration 待新增的提分喜报实体（不可为 {@code null}），建议提供 {@code studentName}、{@code subject}、{@code beforeScore}、{@code afterScore}、{@code batchTitle}
     * @return 数据库受影响行数（成功插入返回 {@code 1}）
     */
    @Override
    public int insertEduCelebration(EduCelebration eduCelebration)
    {
        // 仅在前端未手工指定脱敏名时自动脱敏，允许管理员手工覆盖特殊复姓或昵称的展示效果
        if (StringUtils.isEmpty(eduCelebration.getMaskedName()) && StringUtils.isNotEmpty(eduCelebration.getStudentName()))
        {
            eduCelebration.setMaskedName(maskName(eduCelebration.getStudentName()));
        }
        // 未直接填写提分值且原始分/现考分齐全时，由服务端统一计算差值以防前端算术误差
        if (eduCelebration.getUpgradeScore() == null && eduCelebration.getAfterScore() != null && eduCelebration.getBeforeScore() != null)
        {
            eduCelebration.setUpgradeScore(eduCelebration.getAfterScore().subtract(eduCelebration.getBeforeScore()));
        }
        // 荣誉标签为空时按学校既定高分段与提分幅度阈值自动归档
        if (StringUtils.isEmpty(eduCelebration.getTag()))
        {
            eduCelebration.setTag(computeTag(eduCelebration.getAfterScore(), eduCelebration.getUpgradeScore()));
        }
        eduCelebration.setCreateTime(DateUtils.getNowDate());
        return celebrationMapper.insertEduCelebration(eduCelebration);
    }

    /**
     * 修改指定提分喜报记录（同步重算脱敏姓名、缺省提分差值与荣誉标签）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>脱敏姓名同步：只要入参包含非空 {@code studentName}，即重新调用 {@link #maskName(String)} 覆盖 {@code maskedName}，确保修改学生真实姓名后大屏脱敏名同步刷新。</li>
     *   <li>提分差值补算：若 {@code upgradeScore} 为 {@code null} 且前后分数均不为空，自动计算 {@code afterScore - beforeScore}。</li>
     *   <li>荣誉标签补算：若 {@code tag} 为空字符串或 {@code null}，调用 {@link #computeTag(BigDecimal, BigDecimal)} 重新评定荣誉标签。</li>
     *   <li>更新服务端修改时间 {@code updateTime}，调用 {@link EduCelebrationMapper#updateEduCelebration(EduCelebration)} 执行动态更新。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单表 {@code UPDATE} 依赖数据库原子性）。</li>
     *   <li>权限校验：Service 层无权限注解，由 {@code EduCelebrationController#edit} 校验 {@code edu:celebration:edit} 或 {@code edu:celebration:list}。</li>
     *   <li>参数校验：无 {@code @Validated} 注解，需保证 {@code celebrationId} 有效。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>注意修改时若请求体同时传了 {@code studentName} 与手工修改后的 {@code maskedName}，此处会以 {@code maskName(studentName)} 为准进行覆盖，避免真实姓名与脱敏名不一致。</li>
     *   <li>若 {@code celebrationId} 为 {@code null} 或记录不存在，Mapper 返回 {@code 0}；并发修改无乐观锁控制，后提交覆盖先提交。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code PUT /edu/celebration}（{@code EduCelebrationController#edit}，Controller 预先注入 {@code updateBy}）→ 本方法。</li>
     *   <li>内部依赖：{@link #maskName(String)}、{@link #computeTag(BigDecimal, BigDecimal)}、{@link StringUtils#isNotEmpty(String)}、{@link StringUtils#isEmpty(String)}、{@link DateUtils#getNowDate()}。</li>
     *   <li>下游交互：{@link EduCelebrationMapper#updateEduCelebration(EduCelebration)} → MySQL 表 {@code edu_celebration}。</li>
     *   <li>返回流向：返回更新影响行数给 Controller，经 {@code toAjax(rows)} 包装后返回前端刷新列表与汇总统计。</li>
     * </ul>
     *
     * @param eduCelebration 待更新的提分喜报实体（不可为 {@code null}，必须携带有效主键 {@code celebrationId}）
     * @return 数据库受影响行数（命中更新返回 {@code 1}，未匹配到记录返回 {@code 0}）
     */
    @Override
    public int updateEduCelebration(EduCelebration eduCelebration)
    {
        // 编辑场景下只要传入了 studentName 就强制重算 maskedName，防止修改错别字后脱敏名仍残留旧姓氏
        if (StringUtils.isNotEmpty(eduCelebration.getStudentName()))
        {
            eduCelebration.setMaskedName(maskName(eduCelebration.getStudentName()));
        }
        // 当请求未显式指定提分值时，依据最新前后分数重新求差
        if (eduCelebration.getUpgradeScore() == null && eduCelebration.getAfterScore() != null && eduCelebration.getBeforeScore() != null)
        {
            eduCelebration.setUpgradeScore(eduCelebration.getAfterScore().subtract(eduCelebration.getBeforeScore()));
        }
        // 若前端清空了标签或未传标签，则按当前分值重新计算对应等级标签
        if (StringUtils.isEmpty(eduCelebration.getTag()))
        {
            eduCelebration.setTag(computeTag(eduCelebration.getAfterScore(), eduCelebration.getUpgradeScore()));
        }
        eduCelebration.setUpdateTime(DateUtils.getNowDate());
        return celebrationMapper.updateEduCelebration(eduCelebration);
    }

    /**
     * 批量物理删除提分喜报记录。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>透传主键数组 {@code celebrationIds} 至 {@link EduCelebrationMapper#deleteEduCelebrationByIds(Long[])}，执行 {@code DELETE FROM edu_celebration WHERE celebration_id IN (...)} 不可逆物理删除。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单条批量 {@code DELETE} SQL 原子执行）。</li>
     *   <li>权限校验：Service 层无权限注解，由 {@code EduCelebrationController#remove} 校验 {@code edu:celebration:remove} 或 {@code edu:celebration:list}。</li>
     *   <li>参数校验：无注解校验，依赖路径绑定保证至少包含 1 个合法 ID。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li><b>重要边界：</b>Mapper XML 未对空数组判空，传入 {@code null} 或长度为 0 的数组将生成非法 SQL 并抛出 {@code BadSqlGrammarException}。</li>
     *   <li>物理删除不可恢复；部分主键不存在时仅删除实际存在行并返回实际删除数量。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code DELETE /edu/celebration/{celebrationIds}}（{@code EduCelebrationController#remove}）→ 本方法。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：{@link EduCelebrationMapper#deleteEduCelebrationByIds(Long[])} → MySQL 表 {@code edu_celebration}。</li>
     *   <li>返回流向：返回实际删除条数至 Controller {@code toAjax} 响应前端。</li>
     * </ul>
     *
     * @param celebrationIds 待物理删除的提分喜报主键 ID 数组（不可为 {@code null} 或空数组）
     * @return 数据库实际删除的记录条数
     */
    @Override
    public int deleteEduCelebrationByIds(Long[] celebrationIds)
    {
        return celebrationMapper.deleteEduCelebrationByIds(celebrationIds);
    }

    /**
     * 根据主键 ID 物理删除单条提分喜报记录。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>调用 {@link EduCelebrationMapper#deleteEduCelebrationById(Long)} 物理删除指定记录。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单条 {@code DELETE} 语句原子执行）。</li>
     *   <li>权限与参数校验：Service 层无注解（当前 Controller 层统一暴露批量删除端点 {@link #deleteEduCelebrationByIds(Long[])}）。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>若 {@code celebrationId} 为 {@code null} 或记录不存在，返回 {@code 0}，不抛出异常。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：接口 {@link IEduCelebrationService#deleteEduCelebrationById(Long)} 定义方法（当前工程 Controller 未直接调用）。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：{@link EduCelebrationMapper#deleteEduCelebrationById(Long)} → MySQL 表 {@code edu_celebration}。</li>
     *   <li>返回流向：返回删除受影响行数至调用方。</li>
     * </ul>
     *
     * @param celebrationId 提分喜报主键 ID
     * @return 数据库受影响行数（命中删除返回 {@code 1}，不存在返回 {@code 0}）
     */
    @Override
    public int deleteEduCelebrationById(Long celebrationId)
    {
        return celebrationMapper.deleteEduCelebrationById(celebrationId);
    }

    /**
     * 一键清空提分喜报全表数据（执行 {@code TRUNCATE TABLE}）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>调用 {@link EduCelebrationMapper#cleanEduCelebration()} 执行 {@code truncate table edu_celebration}，瞬间清空全表并重置自增主键。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}；在 MySQL 中 {@code TRUNCATE TABLE} 属于 DDL，会隐式提交且不可回滚。</li>
     *   <li>权限校验：Service 层无权限注解，由 {@code EduCelebrationController#clean} 校验 {@code edu:celebration:list} 并记录 {@code BusinessType.CLEAN} 审计日志。</li>
     *   <li>参数校验：无入参。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>空表执行同样成功（幂等）；操作不可逆，若数据库账户缺少 DROP 权限或存在表级元数据锁超时，将抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code DELETE /edu/celebration/clean}（{@code EduCelebrationController#clean}）→ 本方法。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：{@link EduCelebrationMapper#cleanEduCelebration()} → MySQL 表 {@code edu_celebration}（{@code truncate table}）。</li>
     *   <li>返回流向：方法无返回值（{@code void}），Controller 返回固定提示语 {@code "提分光荣榜数据已全部清空"}。</li>
     * </ul>
     */
    @Override
    public void cleanEduCelebration()
    {
        celebrationMapper.cleanEduCelebration();
    }

    /**
     * 查询提分喜报全局或指定考试批次的聚合统计 KPI（仅统计启用状态 {@code status = '0'}）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>透传批次名称 {@code batchTitle} 至 {@link EduCelebrationMapper#selectCelebrationSummary(String)}。</li>
     *   <li>在数据库侧一次聚合出总人数、最高提分、平均提分（保留 1 位小数）、最高现考分、600+/550+/500+ 人数及提分 100+ 人数。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（只读聚合查询）。</li>
     *   <li>权限校验：Service 层无权限注解；后台 {@code /edu/celebration/summary} 需登录访问，大屏 {@code /screen/celebration/summary} 免登录公开访问。</li>
     *   <li>参数校验：无注解校验，{@code batchTitle} 允许为 {@code null} 或空串。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>当 {@code batchTitle} 为空时统计全表启用记录；当无匹配数据时 SQL 通过 {@code coalesce(..., 0)} 保证所有指标返回 {@code 0} 而非 {@code null}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code GET /edu/celebration/summary}（{@code EduCelebrationController#summary}）</li>
     *       <li>{@code GET /screen/celebration/summary}（{@code DoupiScreenController#getCelebrationSummary}）</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：{@link EduCelebrationMapper#selectCelebrationSummary(String)} → MySQL 表 {@code edu_celebration}。</li>
     *   <li>返回流向：返回包含 8 项 KPI 的 {@code Map<String, Object>} 至前端渲染统计卡片。</li>
     * </ul>
     *
     * @param batchTitle 可选的考试届别/批次标题（精确匹配 {@code edu_celebration.batch_title}）；为空时统计全部正常记录
     * @return 聚合统计 Map（含 {@code totalCount}、{@code maxUpgrade}、{@code avgUpgrade}、{@code maxAfterScore}、{@code countAbove600}、{@code countAbove550}、{@code countAbove500}、{@code countUpgradeOver100}）
     */
    @Override
    public Map<String, Object> selectCelebrationSummary(String batchTitle)
    {
        return celebrationMapper.selectCelebrationSummary(batchTitle);
    }

    /**
     * 查询所有有效考试批次清单及各批次概要统计（按最新创建时间和最大主键倒序）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>调用 {@link EduCelebrationMapper#selectCelebrationBatchList()} 过滤掉空/纯空白 {@code batch_title} 后按批次分组聚合人数、最高提分、平均提分与最近创建时间。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（只读分组查询）。</li>
     *   <li>权限校验：Service 层无权限注解；后台 {@code /edu/celebration/batches} 需登录访问，大屏 {@code /screen/celebration/batches} 免登录放行。</li>
     *   <li>参数校验：无入参。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>SQL 未过滤 {@code status = '0'}，以便后台与大屏选择器和批次管理保持批次清单完整；无有效批次时返回空列表 {@code []}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code GET /edu/celebration/batches}（{@code EduCelebrationController#batches}）</li>
     *       <li>{@code GET /screen/celebration/batches}（{@code DoupiScreenController#getCelebrationBatches}）</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：{@link EduCelebrationMapper#selectCelebrationBatchList()} → MySQL 表 {@code edu_celebration}。</li>
     *   <li>返回流向：返回 {@code List<Map<String, Object>>} 至前端渲染考试批次切换下拉框及概览卡片。</li>
     * </ul>
     *
     * @return 按最新时间倒序排列的批次汇总列表（每项含 {@code batchTitle}、{@code totalCount}、{@code maxUpgrade}、{@code avgUpgrade}、{@code latestTime}）
     */
    @Override
    public List<Map<String, Object>> selectCelebrationBatchList()
    {
        return celebrationMapper.selectCelebrationBatchList();
    }

    /**
     * 智能导入 Excel 提分成绩单：自动识别表头列、容错解析分数、执行姓名脱敏与荣誉标签评定并入库。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>批次名称兜底：若 {@code batchTitle} 为空，默认归档至 {@code "2026年高考提分光荣榜"}。</li>
     *   <li>工作簿校验：使用 Apache POI {@link WorkbookFactory#create(InputStream)} 打开第一个工作表，校验 Sheet 非空且物理行数 {@code > 1}。</li>
     *   <li>表头智能探测：扫描第 0 行单元格文本关键字，自动映射姓名列、选科列、原始分列、现考分列与提分列索引；若未命中任何表头关键字则回退至固定默认列序（0~4）并从第 0 行起读。</li>
     *   <li>逐行清洗与自愈：跳过空行与重复表头行（如“姓名”“学生姓名”）；清洗分数字符串中的非数字字符（如“分”“+”）；若检测到选科列实为纯数字且合法，自适应将其纠偏为 {@code beforeScore} 并将选科设为 {@code "综合"}；缺省提分值时自动做 {@code afterScore - beforeScore}。</li>
     *   <li>脱敏评定落库：生成脱敏姓名（{@link #maskName(String)}）、默认选科 {@code "物化生"}、自动荣誉标签（{@link #computeTag}）、正常状态 {@code "0"} 与操作人，逐条调用 {@link EduCelebrationMapper#insertEduCelebration(EduCelebration)} 插入并统计成功/失败条数。</li>
     *   <li>结果汇总返回：若有任意行失败，拼接全部行级错误提示后抛出 {@link ServiceException}；全部成功则返回包含成功条数的祝贺文案。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li>事务：<b>未标注 {@code @Transactional}</b>。逐行使用独立 {@code try-catch} 插入，若中途某几行报错，先前已插入成功的记录已提交不会回滚，最终抛出异常告知具体失败行号，便于修正后重传错误行。</li>
     *   <li>权限校验：Service 层无权限注解，由 {@code EduCelebrationController#importData} 校验 {@code edu:celebration:list} 并记录 {@code BusinessType.IMPORT} 日志。</li>
     *   <li>参数校验：无 Bean Validation；流关闭依赖 {@code try-with-resources} 自动释放 {@link Workbook}。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>兼容参数说明：{@code updateSupport} 保留自通用导入接口签名，当前版本按纯追加新增入库，暂未依据学生姓名+批次执行覆盖更新。</li>
     *   <li>文件读取或 POI 解析阶段抛出任何异常时，外层 {@code catch (Exception e)} 统一包装为 {@link ServiceException}（{@code "解析Excel表格异常：..."}）抛出（含空表抛出的 {@code ServiceException} 也会被二次包装）。</li>
     *   <li>行级入库异常在内部捕获、计数并通过 {@code log.error} 落盘后汇总抛出，避免单条脏数据中断后续行统计。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/celebration/importData}（{@code EduCelebrationController#importData}，传入上传流与 {@code getUsername()}）→ 本方法。</li>
     *   <li>内部依赖：Apache POI {@link WorkbookFactory}、{@link #getCellValueAsString(Cell)}、{@link #parseScore(String)}、{@link #isNumericString(String)}、{@link #maskName(String)}、{@link #computeTag(BigDecimal, BigDecimal)}、{@link StringUtils}。</li>
     *   <li>下游交互：{@link EduCelebrationMapper#insertEduCelebration(EduCelebration)} → MySQL 表 {@code edu_celebration}。</li>
     *   <li>返回流向：返回导入成功汇总字符串给 Controller 包装为 {@code AjaxResult}；失败时抛出 {@link ServiceException} 交由全局异常处理器返回前端弹窗展示明细。</li>
     * </ul>
     *
     * @param is Excel 文件输入流（支持 {@code .xls} / {@code .xlsx}，不可为 {@code null}）
     * @param updateSupport 是否支持覆盖更新已有记录（接口兼容保留参数，当前逻辑暂未启用覆盖分支）
     * @param operName 当前操作人用户名（写入 {@code create_by}）
     * @param batchTitle 本次导入归属的考试届别/批次标题（为空时默认取 {@code "2026年高考提分光荣榜"}）
     * @return 导入成功结果文案（如 {@code "恭喜您，已成功导入 N 条学子成绩数据！"}）
     * @throws ServiceException 当工作表为空、无有效成绩行、POI 解析失败或存在任意行写入失败时抛出
     */
    @Override
    public String importCelebration(InputStream is, boolean updateSupport, String operName, String batchTitle)
    {
        // 前端未指定或清空批次名称时，默认归属当前主推高考光荣榜批次
        if (StringUtils.isEmpty(batchTitle))
        {
            batchTitle = "2026年高考提分光荣榜";
        }

        int successNum = 0;
        int failureNum = 0;
        StringBuilder successMsg = new StringBuilder();
        StringBuilder failureMsg = new StringBuilder();

        // 使用 try-with-resources 确保 Workbook 在解析结束或异常退出时正确关闭并释放句柄
        try (Workbook workbook = WorkbookFactory.create(is))
        {
            Sheet sheet = workbook.getSheetAt(0);
            if (sheet == null)
            {
                throw new ServiceException("导入Excel表单为空！");
            }

            // 至少需要包含表头与1行数据（<=1 行视为无有效学生成绩）
            int rowCount = sheet.getPhysicalNumberOfRows();
            if (rowCount <= 1)
            {
                throw new ServiceException("Excel表单无有效学生成绩数据！");
            }

            // 识别列头位置：先按标准模板设定默认列序 0..4，再根据表头关键词动态校准以兼容教务不同导出表格
            Row headRow = sheet.getRow(0);
            int nameCol = 0;
            int subjCol = 1;
            int beforeCol = 2;
            int afterCol = 3;
            int upgradeCol = 4;
            boolean hasHeader = false;

            if (headRow != null)
            {
                for (int c = 0; c < headRow.getLastCellNum(); c++)
                {
                    String val = getCellValueAsString(headRow.getCell(c));
                    if (StringUtils.isEmpty(val)) continue;
                    val = val.trim();
                    if (val.contains("姓名")) { nameCol = c; hasHeader = true; }
                    else if (val.contains("选科") || val.contains("科目") || val.contains("方向")) { subjCol = c; hasHeader = true; }
                    else if (val.contains("高考") || val.contains("前考") || val.contains("原始") || val.contains("入学")) { beforeCol = c; hasHeader = true; }
                    else if (val.contains("三调") || val.contains("现考") || val.contains("提升后") || val.contains("本次") || val.contains("二调")) { afterCol = c; hasHeader = true; }
                    else if (val.contains("提分") || val.contains("增幅") || val.contains("对比")) { upgradeCol = c; hasHeader = true; }
                }
            }

            // 若第 0 行未匹配到任何表头关键词，则视为无表头纯数据表，从第 0 行开始读取
            int startRow = hasHeader ? 1 : 0;
            for (int r = startRow; r <= sheet.getLastRowNum(); r++)
            {
                Row row = sheet.getRow(r);
                if (row == null) continue;

                String name = getCellValueAsString(row.getCell(nameCol));
                // 跳过空姓名行或分页合并表格中重复出现的表头占位行
                if (StringUtils.isEmpty(name) || "姓名".equals(name.trim()) || "学生姓名".equals(name.trim()))
                {
                    continue;
                }
                name = name.trim();

                try
                {
                    String subject = getCellValueAsString(row.getCell(subjCol));
                    BigDecimal beforeScore = parseScore(getCellValueAsString(row.getCell(beforeCol)));
                    BigDecimal afterScore = parseScore(getCellValueAsString(row.getCell(afterCol)));
                    BigDecimal upgradeScore = parseScore(getCellValueAsString(row.getCell(upgradeCol)));

                    // 若无选科列或选科为数字，自适应微调：兼容缺省选科列（第二列直接填原始分数）的简表格式
                    if (isNumericString(subject))
                    {
                        // 可能第二列是分数
                        BigDecimal tempBefore = parseScore(subject);
                        if (tempBefore != null)
                        {
                            beforeScore = tempBefore;
                            subject = "综合";
                        }
                    }

                    // 自动计算提分值：仅在表格未提供提分列（或为空）且前后分齐全时做差，尊重原表已有人工核算值
                    if (upgradeScore == null && afterScore != null && beforeScore != null)
                    {
                        upgradeScore = afterScore.subtract(beforeScore);
                    }

                    EduCelebration cel = new EduCelebration();
                    cel.setStudentName(name);
                    cel.setMaskedName(maskName(name));
                    // 选科缺失时回退为默认组合"物化生"，避免大屏卡片选科徽章展示空白
                    cel.setSubject(StringUtils.isNotEmpty(subject) ? subject : "物化生");
                    cel.setBeforeScore(beforeScore);
                    cel.setAfterScore(afterScore);
                    cel.setUpgradeScore(upgradeScore);
                    cel.setBatchTitle(batchTitle);
                    cel.setTag(computeTag(afterScore, upgradeScore));
                    // 默认启用("0")，导入后立即可在大屏光荣榜滚动呈现
                    cel.setStatus("0");
                    cel.setCreateBy(operName);
                    cel.setCreateTime(new Date());

                    celebrationMapper.insertEduCelebration(cel);
                    successNum++;
                }
                catch (Exception e)
                {
                    // 单行异常不立即中断循环，收集全部错误行后再统一上报，减少用户反复修正上传次数
                    failureNum++;
                    String msg = "<br/>第" + (r + 1) + "行学生【" + name + "】导入失败：" + e.getMessage();
                    failureMsg.append(msg);
                    log.error(msg, e);
                }
            }
        }
        catch (Exception e)
        {
            throw new ServiceException("解析Excel表格异常：" + e.getMessage());
        }

        if (failureNum > 0)
        {
            failureMsg.insert(0, "很遗憾，部分成绩导入失败！共 " + failureNum + " 条错误：");
            throw new ServiceException(failureMsg.toString());
        }
        else
        {
            successMsg.append("恭喜您，已成功导入 ").append(successNum).append(" 条学子成绩数据！");
        }
        return successMsg.toString();
    }

    /**
     * 对学生真实姓名执行隐私脱敏处理（用于校园大屏公开展示与脱敏检索）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>若输入为 {@code null} 或空字符串，直接返回空串 {@code ""}。</li>
     *   <li>去除前后空白后依据字符长度分段处理：单字姓名原样返回；两字姓名保留首字、末位替换为 {@code "*"}（如 {@code 张三 -> 张*}）；三字及以上姓名仅保留首字与末字，中间字符全部替换为 {@code "*"}（如 {@code 张三丰 -> 张*丰}、{@code 欧阳修远 -> 欧**远}）。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b><br>
     * 纯静态无状态字符串工具方法，不涉及事务、数据库访问或权限校验。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>支持中文单名、双名、三字名及四字以上少数民族/复姓姓名；空输入返回 {@code ""}，不抛出异常。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@link #insertEduCelebration(EduCelebration)}、{@link #updateEduCelebration(EduCelebration)}、{@link #importCelebration(InputStream, boolean, String, String)}。</li>
     *   <li>内部依赖：{@link StringUtils#isEmpty(String)}。</li>
     *   <li>下游交互：无外部数据表或远程调用。</li>
     *   <li>返回流向：赋值给 {@code EduCelebration.maskedName} 字段并持久化至 {@code edu_celebration.masked_name}，供无登录大屏展示。</li>
     * </ul>
     *
     * @param name 学生真实姓名（允许为 {@code null} 或包含前后空格）
     * @return 脱敏后的展示姓名；入参为空时返回 {@code ""}
     */
    public static String maskName(String name)
    {
        if (StringUtils.isEmpty(name)) return "";
        name = name.trim();
        int len = name.length();
        // 单字名无法进一步隐藏，直接返回原值；两字名仅掩蔽末字以保证姓氏可辨识
        if (len <= 1) return name;
        if (len == 2) return name.charAt(0) + "*";
        StringBuilder sb = new StringBuilder();
        sb.append(name.charAt(0));
        // 三字及以上保留首尾两字，仅对中间 len - 2 位填充星号
        for (int i = 0; i < len - 2; i++)
        {
            sb.append("*");
        }
        sb.append(name.charAt(len - 1));
        return sb.toString();
    }

    /**
     * 根据现考成绩与提分幅度按优先级自动评定荣誉标签。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>高分绝对值优先判定：现考分 {@code >= 660} 评定 {@code "稳录清北"}；{@code >= 620} 评定 {@code "C9名校"}；{@code >= 600} 评定 {@code "特控高分"}。</li>
     *   <li>提分幅度优先于普通高分：提分值 {@code >= 100} 评定 {@code "逆袭百分子"}；{@code >= 60} 评定 {@code "卓越提分"}。</li>
     *   <li>兜底门槛：现考分 {@code >= 500} 评定 {@code "一本冲刺"}；其余均归类为 {@code "显著进步"}。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b><br>
     * 私有纯内存规则计算方法，不涉及事务、权限或数据库交互。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>{@code after} 或 {@code upgrade} 任一为 {@code null} 时安全跳过对应分支判断，最终保底返回 {@code "显著进步"}，不会抛出空指针异常。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@link #insertEduCelebration(EduCelebration)}、{@link #updateEduCelebration(EduCelebration)}、{@link #importCelebration(InputStream, boolean, String, String)}。</li>
     *   <li>内部依赖：无（基于 {@link BigDecimal#compareTo(BigDecimal)} 进行精确数值比较）。</li>
     *   <li>下游交互：无外部交互。</li>
     *   <li>返回流向：写入 {@code EduCelebration.tag} 并落库至 {@code edu_celebration.tag}，用于前端标签徽章渲染与筛选。</li>
     * </ul>
     *
     * @param after 现考/提升后成绩（可为 {@code null}）
     * @param upgrade 提分幅度差值（可为 {@code null}）
     * @return 荣誉标签文本（非空，保底返回 {@code "显著进步"}）
     */
    private String computeTag(BigDecimal after, BigDecimal upgrade)
    {
        // 判定顺序体现宣传权重：顶尖高分(660/620/600) > 大幅逆袭提分(100/60) > 重点线冲刺(500) > 兜底鼓励
        if (after != null && after.compareTo(new BigDecimal("660")) >= 0) return "稳录清北";
        if (after != null && after.compareTo(new BigDecimal("620")) >= 0) return "C9名校";
        if (after != null && after.compareTo(new BigDecimal("600")) >= 0) return "特控高分";
        if (upgrade != null && upgrade.compareTo(new BigDecimal("100")) >= 0) return "逆袭百分子";
        if (upgrade != null && upgrade.compareTo(new BigDecimal("60")) >= 0) return "卓越提分";
        if (after != null && after.compareTo(new BigDecimal("500")) >= 0) return "一本冲刺";
        return "显著进步";
    }

    /**
     * 容错清洗并解析 Excel 单元格中的成绩文本为保留 1 位小数的 {@link BigDecimal}。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>空字符串或 {@code null} 直接返回 {@code null}。</li>
     *   <li>通过正则 {@code [^0-9.]} 剥离文本中的非数字及小数点字符（如 {@code "+125分"}、{@code "612.5分"}、空格等）。</li>
     *   <li>清洗后若仍非空，构造 {@link BigDecimal} 并统一四舍五入保留 1 位小数（{@link RoundingMode#HALF_UP}）。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b><br>
     * 私有纯内存解析工具方法，不涉及事务或权限控制。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>若字符串包含多个小数点（如 {@code "1.2.3"}）或仅含小数点导致 {@code new BigDecimal} 抛出 {@code NumberFormatException}，捕获异常后静默返回 {@code null}，避免阻塞整张成绩单导入。</li>
     *   <li><b>注意：</b>正则同时过滤负号 {@code "-"}，因此退步负值会被解析为正数，依赖人工导出表或直接传提分正值。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@link #importCelebration(InputStream, boolean, String, String)}。</li>
     *   <li>内部依赖：{@link StringUtils#isEmpty(String)}。</li>
     *   <li>下游交互：无外部交互。</li>
     *   <li>返回流向：返回清洗后的 {@link BigDecimal} 分数值，分别赋值给 {@code beforeScore}、{@code afterScore} 与 {@code upgradeScore}。</li>
     * </ul>
     *
     * @param str 待解析的原始单元格成绩文本
     * @return 保留 1 位小数的 {@link BigDecimal} 成绩；为空或格式非法时返回 {@code null}
     */
    private BigDecimal parseScore(String str)
    {
        if (StringUtils.isEmpty(str)) return null;
        try
        {
            // 剥离单位、加号、中文说明及空白字符，兼容如 "625分"、"+88.5" 等常见人工录入格式
            str = str.replaceAll("[^0-9.]", "").trim();
            if (StringUtils.isEmpty(str)) return null;
            return new BigDecimal(str).setScale(1, RoundingMode.HALF_UP);
        }
        catch (Exception e)
        {
            return null;
        }
    }

    /**
     * 判断字符串是否为纯非负整数或小数文本（用于识别“选科列实际填写了分数”的简表格式）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>判空后使用正则 {@code ^[0-9]+(\\.[0-9]+)?$} 校验是否为合法非负数字格式。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b><br>
     * 私有纯内存校验方法，无事务、权限或数据库依赖。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>入参为 {@code null} 或空串时返回 {@code false}；带前后空格或中文字符的字符串返回 {@code false}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@link #importCelebration(InputStream, boolean, String, String)}。</li>
     *   <li>内部依赖：{@link StringUtils#isEmpty(String)}。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：布尔结果用于决定是否触发“第二列数字回填为原始分、选科设为综合”的自适应纠偏逻辑。</li>
     * </ul>
     *
     * @param str 待校验的单元格字符串
     * @return 为非负整数或小数时返回 {@code true}，否则返回 {@code false}
     */
    private boolean isNumericString(String str)
    {
        if (StringUtils.isEmpty(str)) return false;
        return str.matches("^[0-9]+(\\.[0-9]+)?$");
    }

    /**
     * 安全读取 Apache POI 单元格内容并统一转为字符串表示。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>若单元格 {@code cell} 为 {@code null}，返回空串 {@code ""}。</li>
     *   <li>分别处理 {@link CellType#STRING}（直接取文本）、{@link CellType#NUMERIC}（若数值无小数部分则强转 {@code long} 去除 {@code ".0"} 尾缀，否则转浮点字符串）与 {@link CellType#BOOLEAN}。</li>
     *   <li>其他类型（如空单元格 {@code BLANK}、公式单元格 {@code FORMULA}、错误单元格 {@code ERROR}）统一返回空串 {@code ""}。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b><br>
     * 私有纯内存读取辅助方法，不涉及事务、权限或数据库交互。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>通过 {@code d == (long) d} 消除 Excel 整数默认被 POI 读作 {@code 620.0} 的精度展示干扰，防止后续数字或表头匹配受影响。</li>
     *   <li><b>注意：</b>对未求值或 {@code CellType.FORMULA} 类型的公式单元格（如 Excel 内用 {@code =D2-C2} 计算的提分列）返回 {@code ""}，因此若导入表含公式计算提分列，会触发上层 {@code afterScore - beforeScore} 自动重算补齐。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@link #importCelebration(InputStream, boolean, String, String)}（用于读取表头名称及每行学生姓名、选科、成绩文本）。</li>
     *   <li>内部依赖：Apache POI {@link Cell}、{@link CellType}。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：返回非 {@code null} 字符串供列头关键字探测、姓名脱敏与分数清洗解析使用。</li>
     * </ul>
     *
     * @param cell Apache POI 工作表单元格对象（允许为 {@code null}）
     * @return 单元格文本值；为空、公式或不支持类型时返回 {@code ""}
     */
    private String getCellValueAsString(Cell cell)
    {
        if (cell == null) return "";
        if (cell.getCellType() == CellType.STRING) return cell.getStringCellValue();
        if (cell.getCellType() == CellType.NUMERIC) {
            double d = cell.getNumericCellValue();
            // POI 读取数值单元格默认返回 double，整数需去除 ".0" 尾缀以还原原始整数文本
            if (d == (long) d) return String.valueOf((long) d);
            return String.valueOf(d);
        }
        if (cell.getCellType() == CellType.BOOLEAN) return String.valueOf(cell.getBooleanCellValue());
        return "";
    }
}
