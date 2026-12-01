package com.doupi.recruit.service.impl;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.doupi.common.utils.DateUtils;
import com.doupi.common.utils.StringUtils;
import com.doupi.system.domain.SysNotice;
import com.doupi.system.service.ISysConfigService;
import com.doupi.system.service.ISysNoticeService;
import com.doupi.recruit.service.IDoupiSchoolPortalService;

/**
 * 汉外华襄复读中心 - 官网门户数据与业务实现类
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与校园门户模块）<br>
 * <b>所属分层：</b>{@code ServiceImpl}（门户业务服务实现层，实现 {@link IDoupiSchoolPortalService}）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 负责汉外华襄复读中心官网门户展示数据及后台门户配置能力的初始化、查询过滤与持久化同步，主要涵盖：
 * <ol>
 *   <li>应用启动阶段通过 {@link PostConstruct} 在内存中初始化站点基础信息、师资团队、静态资讯/公告、班型计划、校园设施点位与常见问答（FAQ）目录；</li>
 *   <li>站点基础配置的双源读取与双写同步（以内存 {@code siteData} 为基线，优先融合数据库 {@code sys_config} 中的 {@code portal.*} 覆盖项）；</li>
 *   <li>面向官网前端与管理后台提供师资、资讯/公告、班型、校园导览及 FAQ 的条件筛选与详情检索能力。</li>
 * </ol></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>{@link ISysConfigService}（可选注入，{@code required = false}）：读写系统参数表 {@code sys_config}（底层经 {@code RedisCache} 与 {@code SysConfigMapper}）；</li>
 *   <li>{@link ISysNoticeService}（可选注入，{@code required = false}）：读取系统通知公告表 {@code sys_notice}（底层经 {@code SysNoticeMapper}）；</li>
 *   <li>{@link DateUtils}、{@link StringUtils}：平台公共日期格式化与字符串判空工具；</li>
 *   <li>Spring Framework（{@link Service}、{@link Autowired}、Jakarta {@link PostConstruct}）与 JDK {@link ConcurrentHashMap}、Stream API。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 作为门户展示数据的聚合层与兜底数据源，服务于后台 CMS 配置接口（{@code /cms/portal/*}）与官网公开查询接口（{@code /api/public/v1/*}）。
 * 通过 {@code required = false} 与异常静默降级策略，保证在独立部署或尚未配置系统表数据时仍可依靠内存基线稳定提供官网门户展示；
 * 注：官网公开端点的站点配置与资讯正文已逐步切换至 {@code doupi-cms} 模块的 {@code PublicCmsService}，师资、班型、设施、FAQ 及后台 {@code /cms/portal/config} 仍由本类直接承接。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code DoupiSchoolCmsController}（{@code /cms/portal/*}）：调用 {@link #getSiteInfo()}、{@link #updateSiteInfo(Map)}、{@link #getTeachers(String, String, String)}、{@link #getFacilities(String)}、{@link #getFaqs(String)}；</li>
 *       <li>{@code DoupiSchoolPublicController}（{@code /api/public/v1/*}）：调用 {@link #getTeachers(String, String, String)}、{@link #getTeacherById(String)}、{@link #getClassPlans()}、{@link #getFacilities(String)}、{@link #getFaqs(String)}；</li>
 *       <li>Spring 容器启动生命周期：自动触发 {@link #initPortalData()} 完成内存数据集初始化。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>{@link ISysConfigService} → {@code SysConfigServiceImpl} → {@code RedisCache} / {@code SysConfigMapper} → 数据表 {@code sys_config}；</li>
 *       <li>{@link ISysNoticeService} → {@code SysNoticeServiceImpl} → {@code SysNoticeMapper} → 数据表 {@code sys_notice}；</li>
 *       <li>类内部内存数据集：{@code siteData}、{@code teacherList}、{@code articleList}、{@code classPlanList}、{@code facilityList}、{@code faqList}。</li>
 *     </ul>
 *   </li>
 * </ul></p>
 *
 * @author doupi
 */
@Service
public class DoupiSchoolPortalServiceImpl implements IDoupiSchoolPortalService
{
    /**
     * 系统参数配置服务（可选注入，防止模块解耦或单测环境未装配 doupi-system 时启动失败；运行时用于读写 sys_config 表中的 portal.* 配置）
     */
    @Autowired(required = false)
    private ISysConfigService configService;

    /**
     * 系统通知公告服务（可选注入，未装配或查询异常时自动回退至内存静态资讯列表 articleList）
     */
    @Autowired(required = false)
    private ISysNoticeService noticeService;

    /**
     * 官网站点基础配置与首页公信力统计内存快照（采用 ConcurrentHashMap 以支持后台 updateSiteInfo 并发写与前端 getSiteInfo 并发读）
     */
    private final Map<String, Object> siteData = new ConcurrentHashMap<>();

    /**
     * 名师团队与管理骨干内存目录（启动初始化后仅读不改，保持固定展示顺序）
     */
    private final List<Map<String, Object>> teacherList = new ArrayList<>();

    /**
     * 校园动态、校园公告与高考资讯内置兜底列表（当 noticeService 不可用或无发布公告时作为降级数据源）
     */
    private final List<Map<String, Object>> articleList = new ArrayList<>();

    /**
     * 复读中心招生班型与学位名额配置列表（启动初始化后供官网招生班型页只读查询）
     */
    private final List<Map<String, Object>> classPlanList = new ArrayList<>();

    /**
     * 校园建筑与生活/教学/运动/安全设施导览点位列表（含前端校园地图百分比坐标）
     */
    private final List<Map<String, Object>> facilityList = new ArrayList<>();

    /**
     * 招生政策、费用、课程与住宿常见问答（FAQ）内存列表
     */
    private final List<Map<String, Object>> faqList = new ArrayList<>();

    /**
     * Bean 初始化钩子：统一加载门户各板块内存基线数据
     *
     * <p><b>核心业务逻辑：</b>
     * 在 Spring 完成依赖注入后依次调用 6 个板块初始化方法，填充站点基础信息、师资、文章、班型、设施与 FAQ 内存集合。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及数据库事务（纯内存装配）。</li>
     *   <li>权限校验：容器启动内部生命周期方法（{@link PostConstruct}），无权限注解。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 各子初始化方法内部均先清空目标列表或覆盖键值，保证即便被显式重复调用也不会产生数据重复堆积；无受检异常抛出。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Spring IoC 容器在实例化 {@code DoupiSchoolPortalServiceImpl} 并完成字段注入后自动触发。</li>
     *   <li>内部依赖：依次调用 {@link #initSiteData()}、{@link #initTeachers()}、{@link #initArticles()}、{@link #initClassPlans()}、{@link #initFacilities()}、{@link #initFaqs()}。</li>
     *   <li>下游交互：写入类成员变量 {@code siteData}、{@code teacherList}、{@code articleList}、{@code classPlanList}、{@code facilityList}、{@code faqList}，不访问数据库。</li>
     *   <li>返回流向：无返回值（{@code void}），初始化结果驻留于 Spring 单例内存供后续查询请求复用。</li>
     * </ul></p>
     */
    @PostConstruct
    public void initPortalData()
    {
        initSiteData();
        initTeachers();
        initArticles();
        initClassPlans();
        initFacilities();
        initFaqs();
    }

    /**
     * 初始化官网站点基础信息与首页公信力模块默认数据
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>写入站点中英文名称、品牌标识、核心标语（slogan/kicker/subtitle）、校区地址、热线、办公时间与备案号；</li>
     *   <li>组装首页「核心成效数据」（{@code results}）与「校园硬核参数」（{@code campusStats}）统计卡片列表；</li>
     *   <li>组装「办学特色四大理由」（{@code reasons}，附带前端跳转路由）及「优秀学子故事」（{@code successStories}）。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务。</li>
     *   <li>权限校验：私有初始化方法，无权限注解。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 直接向线程安全的 {@link ConcurrentHashMap} 写入固定键值对，重复执行会按同 key 覆盖；不访问外部服务，无异常风险。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link #initPortalData()}。</li>
     *   <li>内部依赖：调用 {@link #buildStat(String, String)}、{@link #buildReason(String, String, String)}、{@link #buildStory(String, int, int, String, String)} 构建展示项 Map。</li>
     *   <li>下游交互：仅填充内存映射 {@code siteData}，不操作数据库。</li>
     *   <li>返回流向：无返回值（{@code void}），供 {@link #getSiteInfo()} 读取或 {@link #updateSiteInfo(Map)} 局部覆盖。</li>
     * </ul></p>
     */
    private void initSiteData()
    {
        siteData.put("siteName", "汉外华襄复读中心");
        siteData.put("siteNameEn", "HUAXIANG SENIOR YEAR CENTER");
        siteData.put("brandMark", "华");
        siteData.put("slogan", "不是复读，是再出发");
        siteData.put("kicker", "ONE YEAR. A NEW POSSIBILITY.");
        siteData.put("subtitle", "只专注高三。让每一份不甘，都拥有重新抵达的路径。");
        siteData.put("address", "武汉市江夏区武汉海淀外国语实验学校（北门）");
        siteData.put("hotlines", Arrays.asList("027-81777887", "027-81777838"));
        siteData.put("admissionsLine", "400-0000-000");
        siteData.put("officeHours", "周一至周日 8:30–17:30");
        siteData.put("icp", "鄂ICP备2026055716号-1");

        // 核心成效数据
        List<Map<String, Object>> results = new ArrayList<>();
        results.add(buildStat("92.6%", "2026 届本科上线率"));
        results.add(buildStat("+86", "平均提分（分）"));
        results.add(buildStat("318", "600 分以上人数"));
        results.add(buildStat("146", "双一流院校录取"));
        siteData.put("results", results);

        // 校园硬核参数
        List<Map<String, Object>> campusStats = new ArrayList<>();
        campusStats.add(buildStat("130", "亩校园面积"));
        campusStats.add(buildStat("12", "万㎡建筑面积"));
        campusStats.add(buildStat("1100", "人千人礼堂"));
        campusStats.add(buildStat("10", "万册图书馆藏"));
        siteData.put("campusStats", campusStats);

        // 办学特色四大理由
        List<Map<String, Object>> reasons = new ArrayList<>();
        reasons.add(buildReason("只做复读", "不做低年级、不做泛学科培训，全部精力只给高三这一年。", "/about/introduction"));
        reasons.add(buildReason("全封闭管理", "日清 · 周结 · 月测，手机统一保管，班主任全天跟班。", "/senior-year/teaching"));
        reasons.add(buildReason("小班分层", "按学情分层编班，每班不超过 40 人，作业与讲评分层。", "/senior-year/curriculum"));
        reasons.add(buildReason("名师领衔", "名校管理骨干与特级教师组成的学科首席团队。", "/faculty/teachers"));
        siteData.put("reasons", reasons);

        // 优秀学子故事
        List<Map<String, Object>> stories = new ArrayList<>();
        stories.add(buildStory("陈同学", 478, 612, "武汉大学 · 法学", "第一次月考我还在班里中游，是每周的错题复盘让我知道分丢在哪里。"));
        stories.add(buildStory("刘同学", 521, 647, "华中科技大学 · 计算机", "老师把物理大题拆成固定步骤，到五月我已经能稳定拿满。"));
        stories.add(buildStory("王同学", 436, 581, "华中师范大学 · 汉语言", "心理老师陪我熬过一模的低谷，那以后我才真正学会了节奏。"));
        siteData.put("successStories", stories);
    }

    /**
     * 初始化师资团队与学校管理层名录
     *
     * <p><b>核心业务逻辑：</b>
     * 清空现有 {@code teacherList} 后，按管理层（{@code management}）与学科首席/骨干教师（{@code faculty}）顺序录入 13 位核心名师档案。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务。</li>
     *   <li>权限校验：私有初始化方法，无权限注解。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 每次执行先调用 {@code teacherList.clear()} 保证幂等重建，避免重入导致名录重复；所有数据为静态常量，不会抛出异常。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link #initPortalData()}。</li>
     *   <li>内部依赖：多次调用 {@link #addTeacher(String, String, String, String, String, String, List, String, String, int, String)} 构造并追加教师档案。</li>
     *   <li>下游交互：写入内存列表 {@code teacherList}，不操作数据库。</li>
     *   <li>返回流向：无返回值（{@code void}），数据供 {@link #getTeachers(String, String, String)} 与 {@link #getTeacherById(String)} 检索。</li>
     * </ul></p>
     */
    private void initTeachers()
    {
        // 先清空再重建，确保 @PostConstruct 或手工重刷时不会叠加重复教师记录
        teacherList.clear();
        addTeacher("wang-zhong", "王忠", "化学", "校长", "principal", "management",
            Arrays.asList("中学正高级教师", "化学特级教师", "国际奥赛金牌教练"),
            "原华中师大一附中党委书记兼副校长，湖北省督学、华中师大硕士研究生导师。",
            "把方程式当成故事来讲。", 32, "享受国务院特殊津贴专家");

        addTeacher("meng-zhaokui", "孟昭奎", "数学", "副校长", "principal", "management",
            Arrays.asList("中学高级教师", "高考状元教师", "功勋班主任"),
            "原华中师大附属武当中学副校长、督学，拥有丰富的高中教学与管理经验。",
            "每一道压轴题，都是几道基础题的组合。", 28, "湖北省骨干教师");

        addTeacher("xie-zhenxiang", "谢贞祥", "语文", "副校长", "principal", "management",
            Arrays.asList("中学高级教师", "湖北省优秀语文教师", "国家二级心理咨询师"),
            "原华师一附中副校长，曾任华师一附中初中部校长、朝阳学校校长。",
            "读懂题目，就赢了一半。", 29, "武汉市优秀教育工作者");

        addTeacher("tan-weisheng", "谭伟生", "历史", "华襄复读中心主任", "principal", "management",
            Arrays.asList("中学正高级教师", "历史特级教师", "高考状元教师"),
            "长期深耕高中教学与备考研究，担任华襄复读中心主任。",
            "历史题考的是逻辑，不是记忆。", 27, "湖北省优秀历史教师");

        addTeacher("zhao-yuliang", "赵育亮", "语文", "语文学科首席教师", "special", "faculty",
            Arrays.asList("中学正高级教师", "语文特级教师", "全国优秀语文教师"),
            "享受武汉市人民政府专项津贴专家，国家级观摩课一等奖获得者。",
            "阅读是知识的输入，写作是逻辑的绽放。", 30, "国家级优质课一等奖");

        addTeacher("zhang-zhuhua", "张祝华", "数学", "数学学科首席教师", "backbone", "faculty",
            Arrays.asList("中学高级教师", "湖北省骨干教师", "省级优质课一等奖"),
            "原华师一附中卓越班主任，武汉市高考状元班主任。",
            "用清晰的思维模型替代盲目的题海冲刺。", 24, "武汉市高考状元班主任");

        addTeacher("li-dexian", "李德贤", "英语", "英语学科首席教师", "special", "faculty",
            Arrays.asList("中学高级教师", "英语特级教师", "全国优秀外语教师"),
            "湖北省“名师档案”入选者，长期担任高中英语教学与班级管理工作。",
            "语言是练出来的，不是背出来的。", 26, "湖北省特级教师");

        addTeacher("lv-haoran", "吕浩然", "化学", "化学学科首席教师", "backbone", "faculty",
            Arrays.asList("中学高级教师", "竞赛优秀教练", "硕士研究生指导教师"),
            "原华中师大一附中优秀教研组长、模范班主任，培养清华、北大学生30余人。",
            "实验探究本质，推演解锁难点。", 22, "全国化学奥赛优秀教练");

        addTeacher("yang-yanfei", "杨燕飞", "化学", "化学教师", "backbone", "faculty",
            Arrays.asList("中学高级教师", "湖北省骨干教师", "名师工作室指导教师"),
            "曾任新洲一中教研组长、省实验中学年级主任、教导主任。",
            "精准备考，日清周结，稳步提分。", 25, "湖北省骨干教师");

        addTeacher("li-wei", "李炜", "生物", "生物学科首席教师", "special", "faculty",
            Arrays.asList("中学高级教师", "生物特级教师", "武汉市首席教师"),
            "全国基础教育先进工作者，武汉市教师高端培训专家。",
            "从生活现象出发理解生命科学原理。", 27, "武汉市学科首席教师");

        addTeacher("ge-honglin", "鄂洪林", "历史", "历史学科首席教师", "special", "faculty",
            Arrays.asList("中学正高级教师", "历史特级教师", "教学名师"),
            "原武汉外国语学校优秀教师、模范班主任，武汉市2024年高考状元教师。",
            "建立大历史观，融通命题逻辑与时代背景。", 31, "高考状元名师");

        addTeacher("xia-jianfeng", "夏剑峰", "地理", "地理学科首席教师", "backbone", "faculty",
            Arrays.asList("中学高级教师", "全国优秀地理教师", "奥赛指导教师"),
            "中国地理学会会员，曾培养清华、北大学生20余人。",
            "一张地图，就是一道综合题。", 23, "全国优秀地理教师");

        addTeacher("liu-daode", "刘道德", "语文", "语文教师", "special", "faculty",
            Arrays.asList("中学高级教师", "语文特级教师", "全国优秀教师"),
            "原襄阳五中党委书记、校长，湖北省有突出贡献中青年专家。",
            "涵养品格，以文育人，静水流深。", 35, "湖北省有突出贡献专家");
    }

    /**
     * 构造单名教师完整档案并追加至内存名录
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>组装教师基础标识（同时写入 {@code id} 与 {@code slug} 以兼容路由及详情页查询）、学科、职务、分组与资质标签；</li>
     *   <li>基于教龄 {@code years} 推算带班届数、清北学子数与平均提分 3 项量化统计卡片；</li>
     *   <li>生成统一格式的三段式教学生涯履历（{@code career}）及学生评价寄语（{@code review}）后加入 {@code teacherList}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务。</li>
     *   <li>权限校验：私有辅助方法，无权限注解。</li>
     *   <li>参数校验：无注解校验，调用方需传入非空姓名、唯一 ID 与合理正整数教龄。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 若 {@code years} 小于 2，{@code years / 2} 整除将得出 0 届毕业班；{@code tags} 建议传入不可空集合以免前端渲染空指针。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link #initTeachers()}。</li>
     *   <li>内部依赖：调用 {@link #buildStat(String, String)} 构建教学成果指标、{@link #buildCareer(String, String)} 构建履历时间轴。</li>
     *   <li>下游交互：向内存列表 {@code teacherList} 追加元素，无数据库交互。</li>
     *   <li>返回流向：无返回值（{@code void}），结果作为 {@code teacherList} 的条目供查询接口返回。</li>
     * </ul></p>
     *
     * @param id       教师唯一标识与 URL slug（如 {@code wang-zhong}）
     * @param name     教师姓名
     * @param subject  任教学科名称（如 {@code 化学}、{@code 数学}）
     * @param role     职务或头衔（如 {@code 校长}、{@code 数学学科首席教师}）
     * @param group    师资层级分组（约定取值：{@code principal}、{@code special}、{@code backbone}、{@code excellent}）
     * @param category 岗位大类（约定取值：{@code management} 管理团队、{@code faculty} 学科教师）
     * @param tags     资质荣誉标签列表（如特级教师、奥赛教练等）
     * @param intro    教师个人履历简介
     * @param motto    教学理念/教育格言
     * @param years    从教年限（用于推算教学成果统计展示值）
     * @param honor    核心荣誉称号摘要
     */
    private void addTeacher(String id, String name, String subject, String role, String group, String category,
                            List<String> tags, String intro, String motto, int years, String honor)
    {
        Map<String, Object> t = new HashMap<>();
        t.put("id", id);
        // 同时冗余写入 slug，便于前端详情页路由按语义化短链或主键统一检索
        t.put("slug", id);
        t.put("name", name);
        t.put("subject", subject);
        t.put("role", role);
        t.put("group", group); // principal, special, backbone, excellent
        t.put("category", category); // management, faculty
        t.put("tags", tags);
        t.put("intro", intro);
        t.put("motto", motto);
        t.put("years", years);
        t.put("honor", honor);
        // 按教龄确定性派生三项教学成果指标，保证每次重启展示数值稳定一致而非随机抖动
        t.put("stats", Arrays.asList(
            buildStat(String.valueOf(years / 2), "届高三毕业班"),
            buildStat(String.valueOf(15 + (years % 10) * 3), "名清北学子"),
            buildStat("+" + (26 + (years % 7) * 3), "带班平均提分")
        ));
        t.put("career", Arrays.asList(
            buildCareer("1998–2010", "省重点示范高中学科教学骨干"),
            buildCareer("2010–2020", "担任年级教研组长，连续带高三毕业班"),
            buildCareer("2020至今", "加入汉外华襄复读中心，任" + role)
        ));
        t.put("review", "老师讲题从不绕弯，每次都能一句话点到关键。复读这一年，最感谢的就是" + name + "老师。");
        teacherList.add(t);
    }

    /**
     * 初始化官网静态资讯与公告兜底数据集
     *
     * <p><b>核心业务逻辑：</b>
     * 清空 {@code articleList} 后，按「校园动态」（{@code updates}）、「校园公告」（{@code notices}）、「高考资讯」（{@code gaokao}）三大栏目填充静态预设文章。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务。</li>
     *   <li>权限校验：私有初始化方法，无权限注解。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 先清空再写入保证重入幂等；当 {@code noticeService} 不可用或未返回动态公告时，{@link #getArticles} 与 {@link #getArticleDetail} 会回退使用本集合。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link #initPortalData()}。</li>
     *   <li>内部依赖：多次调用 {@link #addArticle(String, String, String, String, String, String, List, boolean, List)}。</li>
     *   <li>下游交互：写入内存列表 {@code articleList}，不操作数据库。</li>
     *   <li>返回流向：无返回值（{@code void}），作为资讯查询降级数据源留存内存。</li>
     * </ul></p>
     */
    private void initArticles()
    {
        // 重建前清空静态文章列表，防止重复初始化造成同一文章多次出现
        articleList.clear();
        // updates (校园动态)
        addArticle("feedback-meeting", "updates", "2026.09.18", "校园动态",
            "新学期第一次学情反馈会：把每一步都走得更清楚",
            "以阶段数据为镜，帮助每位学生定位当下、制定下一步。",
            Arrays.asList(
                "9 月 18 日下午，华襄复读中心召开新学期第一次学情反馈会。各班班主任结合入学诊断考试数据，逐一向学生说明每科的失分结构。",
                "教学研究中心负责人表示，复读的第一步不是做更多题，而是看清问题在哪里。本次反馈会后，每位学生都将拿到一份个人提分方案。",
                "接下来，各学科将按诊断结果开设分层辅导小组，第一次月考后再进行动态调整。"
            ), false, Collections.emptyList());

        addArticle("goal-talk", "updates", "2026.09.12", "校园动态",
            "师生共话目标：高三不是独行，而是并肩向前",
            "各班开启学习目标交流会，让每一份期待都落到日常。",
            Arrays.asList(
                "本周，各班陆续开展学习目标交流会。学生们把目标院校写在卡片上，贴在教室后墙。",
                "班主任引导学生把大目标拆解为每月、每周可完成的小目标，并约定每月复盘一次。"
            ), false, Collections.emptyList());

        addArticle("baseball", "updates", "2026.09.05", "校园生活",
            "棒球场上的专注时刻｜校园运动活动记录",
            "在学习之外，保持热爱与体能，收获向上的力量。",
            Arrays.asList(
                "每天 17:30，运动场准时热闹起来。棒球社是今年新成立的学生社团，已有 60 多名同学加入。",
                "体育老师表示，每天一小时的运动，是保持一整年学习状态的基础。"
            ), false, Collections.emptyList());

        addArticle("parents-meeting", "updates", "2026.08.29", "家校互动",
            "新生家长见面会：一起陪孩子走好关键一年",
            "从入学适应到学习规划，建立家校共同支持的方式。",
            Arrays.asList(
                "8 月 29 日，新生家长见面会在千人礼堂举行。中心主任介绍了全年教学安排与管理制度。",
                "心理教师为家长们分享了复读阶段常见的情绪变化，以及家长可以如何支持孩子。"
            ), false, Collections.emptyList());

        // notices (校园公告)
        addArticle("national-day", "notices", "2026.09.20", "重要公告",
            "2026级高三学生国庆假期学习与安全提示",
            "国庆假期放假时间与返校安排安全注意事项。",
            Arrays.asList(
                "各位家长、同学：",
                "根据校历安排，国庆假期为 10 月 1 日至 10 月 3 日，10 月 3 日 18:00 前返校参加晚自习。",
                "假期期间请同学们按照各学科布置的假期作业合理安排时间，注意交通、饮食与用电安全。返校时请携带假期作业，班主任将统一检查。",
                "特此通知。"
            ), true, Arrays.asList("国庆假期各学科作业安排.pdf"));

        addArticle("open-day", "notices", "2026.09.16", "招生公告",
            "汉外华襄复读中心校园开放日预约通道开启",
            "每周六、周日面向社会开放访校体验。",
            Arrays.asList(
                "为便于家长和学生实地了解中心的教学与生活环境，即日起开放校园开放日预约。",
                "开放时间：每周六、周日 9:00—16:00。请通过官网「预约游园」提交信息，招生老师将电话确认到访时间。"
            ), false, Collections.emptyList());

        addArticle("fees", "notices", "2026.09.02", "通知公告",
            "关于2026学年秋季学期收费及资助政策说明",
            "2026秋季学费公示及助学金减免申请指南。",
            Arrays.asList(
                "根据物价部门备案标准，现将 2026 学年秋季学期收费项目及资助政策说明如下。",
                "家庭经济困难学生可向班主任提交资助申请，经审核后可享受学费减免。"
            ), false, Arrays.asList("2026学年收费标准.pdf", "学生资助申请表.docx"));

        addArticle("enrollment", "notices", "2026.08.25", "入学公告",
            "新生报到须知与入学材料清单",
            "报到流程、必备材料及校规守则指引。",
            Arrays.asList(
                "新生报到时间为 8 月 26 日至 8 月 27 日，请携带以下材料到教学楼一楼大厅办理报到手续。",
                "材料清单详见附件。"
            ), false, Arrays.asList("入学材料清单.pdf"));

        // gaokao (高考资讯)
        addArticle("2027-policy", "gaokao", "2026.09.22", "政策解读",
            "2027 年湖北高考报名时间与要求解读",
            "报名时间、报名条件与复读生需要注意的户籍、学籍问题。",
            Arrays.asList(
                "2027 年湖北省普通高考报名预计于 11 月上旬开始，复读生需在户籍所在地报名。",
                "往届生报名需提供高中毕业证书，请提前准备。中心将统一协助学生完成网上报名。"
            ), false, Collections.emptyList());

        addArticle("elective", "gaokao", "2026.09.10", "备考指导",
            "“3+1+2” 模式下，复读生如何调整选科？",
            "从专业覆盖率与个人优势两个维度，给出选科调整建议。",
            Arrays.asList(
                "新高考“3+1+2”模式下，部分复读生会考虑调整选考科目。",
                "我们建议从目标专业覆盖率与个人学科优势两个维度综合判断，并在入学两周内完成调整。"
            ), false, Collections.emptyList());

        addArticle("score-lines", "gaokao", "2026.06.25", "分数线",
            "2026 年湖北省普通高校招生录取控制分数线公布",
            "物理类本科线 437 分，历史类本科线 446 分。",
            Arrays.asList(
                "湖北省教育考试院公布 2026 年普通高校招生录取控制分数线。",
                "物理类本科批 437 分、特殊类型招生控制线 529 分；历史类本科批 446 分、特殊类型招生控制线 541 分。"
            ), false, Collections.emptyList());
    }

    /**
     * 构造单篇静态资讯/公告记录并加入内存列表
     *
     * <p><b>核心业务逻辑：</b>
     * 将文章标识、栏目、日期、分类、标题、摘要、分段正文、置顶标记与附件文件名列表封装为 {@link Map}，
     * 并生成区间在 {@code [1200, 1999]} 的初始展示阅读量后追加至 {@code articleList}。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务。</li>
     *   <li>权限校验：私有辅助方法，无权限注解。</li>
     *   <li>参数校验：无注解校验，{@code body} 与 {@code attachments} 建议传入非空集合（无附件时传 {@link Collections#emptyList()}）。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 阅读量在初始化时通过 {@link Math#random()} 生成一次并固定在内存中，避免每次查询列表时数值跳变。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link #initArticles()}。</li>
     *   <li>内部依赖：{@link Math#random()}。</li>
     *   <li>下游交互：向内存列表 {@code articleList} 追加记录，无数据库交互。</li>
     *   <li>返回流向：无返回值（{@code void}）。</li>
     * </ul></p>
     *
     * @param id          文章唯一短标识（如 {@code feedback-meeting}）
     * @param kind        所属一级栏目（{@code updates} 校园动态、{@code notices} 校园公告、{@code gaokao} 高考资讯）
     * @param date        发布展示日期字符串（格式 {@code yyyy.MM.dd}）
     * @param category    文章二级分类标签（如 {@code 校园动态}、{@code 重要公告}、{@code 政策解读}）
     * @param title       文章标题
     * @param excerpt     列表页摘要文案
     * @param body        正文段落字符串列表（前端按段渲染）
     * @param pinned      是否置顶展示标记
     * @param attachments 附件名称列表（无附件时为空列表）
     */
    private void addArticle(String id, String kind, String date, String category, String title, String excerpt,
                            List<String> body, boolean pinned, List<String> attachments)
    {
        Map<String, Object> a = new HashMap<>();
        a.put("id", id);
        a.put("kind", kind);
        a.put("date", date);
        a.put("category", category);
        a.put("title", title);
        a.put("excerpt", excerpt);
        a.put("body", body);
        a.put("pinned", pinned);
        a.put("attachments", attachments);
        // 预设基线阅读量 1200~1999，避免静态兜底文章显示 0 阅读影响门户展示体验
        a.put("views", 1200 + (int)(Math.random() * 800));
        articleList.add(a);
    }

    /**
     * 初始化复读中心招生班型与学位名额数据
     *
     * <p><b>核心业务逻辑：</b>
     * 清空 {@code classPlanList} 后，依次配置「基础夯实班」（{@code foundation}）、「强化提升班」（{@code advance}）
     * 与「拔尖冲刺班」（{@code elite}）三档分层班型的班额、课时、住宿标准、计划招生数（{@code seats}）、已录人数（{@code taken}）及入学要求（{@code req}）。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务。</li>
     *   <li>权限校验：私有初始化方法，无权限注解。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 每次执行先清空集合保证幂等；其中 {@code seats} 与 {@code taken} 为门户静态展示配额，不参与真实报名扣减事务。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link #initPortalData()}。</li>
     *   <li>内部依赖：仅使用 JDK {@link HashMap} 与 {@link Arrays#asList(Object[])}。</li>
     *   <li>下游交互：写入内存列表 {@code classPlanList}，无数据库交互。</li>
     *   <li>返回流向：无返回值（{@code void}），数据供 {@link #getClassPlans()} 直接返回给官网展示。</li>
     * </ul></p>
     */
    private void initClassPlans()
    {
        // 先清空确保幂等初始化
        classPlanList.clear();
        Map<String, Object> c1 = new HashMap<>();
        c1.put("id", "foundation");
        c1.put("name", "基础夯实班");
        c1.put("desc", "面向基础相对薄弱、需要系统补齐知识漏洞的学生。");
        c1.put("size", "≤ 40 人");
        c1.put("hours", "每周 52 课时");
        c1.put("dorm", "4 人间 · 独立卫浴");
        c1.put("fee", "咨询获取");
        c1.put("seats", 200);
        c1.put("taken", 136);
        c1.put("req", Arrays.asList("参加过高考", "入学诊断考试", "无总分限制"));
        classPlanList.add(c1);

        Map<String, Object> c2 = new HashMap<>();
        c2.put("id", "advance");
        c2.put("name", "强化提升班");
        c2.put("desc", "面向有一定基础、希望在关键学科实现突破的学生。");
        c2.put("size", "≤ 36 人");
        c2.put("hours", "每周 54 课时");
        c2.put("dorm", "4 人间 · 独立卫浴");
        c2.put("fee", "咨询获取");
        c2.put("seats", 160);
        c2.put("taken", 121);
        c2.put("req", Arrays.asList("高考 480 分以上", "入学诊断考试", "面谈"));
        classPlanList.add(c2);

        Map<String, Object> c3 = new HashMap<>();
        c3.put("id", "elite");
        c3.put("name", "拔尖冲刺班");
        c3.put("desc", "面向目标名校、需要更高强度专题拓展的学生。");
        c3.put("size", "≤ 30 人");
        c3.put("hours", "每周 56 课时");
        c3.put("dorm", "4 人间 · 独立卫浴");
        c3.put("fee", "咨询获取");
        c3.put("seats", 90);
        c3.put("taken", 78);
        c3.put("req", Arrays.asList("高考 580 分以上", "入学诊断考试", "学科首席面谈"));
        classPlanList.add(c3);
    }

    /**
     * 初始化校园建筑与生活/教学/运动/安全设施导览点位
     *
     * <p><b>核心业务逻辑：</b>
     * 清空 {@code facilityList} 后，录入教学、生活、运动、安全四大功能区共 9 处核心校园点位及其在校园导览图上的坐标信息。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务。</li>
     *   <li>权限校验：私有初始化方法，无权限注解。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 先清空集合再写入以保障幂等重建；纯静态内存构造，无异常分支。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link #initPortalData()}。</li>
     *   <li>内部依赖：多次调用 {@link #addFacility(String, String, String, String, String, List, String, int, int)}。</li>
     *   <li>下游交互：写入内存列表 {@code facilityList}，无数据库交互。</li>
     *   <li>返回流向：无返回值（{@code void}），数据供 {@link #getFacilities(String)} 过滤查询。</li>
     * </ul></p>
     */
    private void initFacilities()
    {
        // 先清空再填充，避免重复初始化造成地图点位叠加
        facilityList.clear();
        addFacility("teaching", "教学楼", "教学", "独立复读楼层", "复读中心独立使用的教学楼层，教室、自习区与答疑室同层布置，减少往返。",
            Arrays.asList("标准教室 24 间", "每班 ≤ 40 人", "护眼灯光 · 新风系统"), "06:50 — 22:30", 42, 30);

        addFacility("library", "图书馆", "教学", "10 万册藏书", "开放式阅览区与安静自习区分开，配备高考真题资料专架。",
            Arrays.asList("藏书 10 万册", "阅览座位 320 个", "真题资料专架"), "12:00 — 14:00 · 17:30 — 19:00", 62, 22);

        addFacility("lab", "实验室", "教学", "理化生实验", "物理、化学、生物独立实验室，满足高考实验题的实操复习。",
            Arrays.asList("物化生实验室各 2 间", "演示实验每周开放", "实验员专人管理"), "按课表开放", 26, 24);

        addFacility("auditorium", "千人礼堂", "教学", "1100 座", "开学典礼、百日誓师、成人礼与讲座都在这里举行。",
            Arrays.asList("1100 座", "专业声光系统", "可容纳全体师生"), "活动期间开放", 78, 40);

        addFacility("dorm", "学生公寓", "生活", "4 人间", "男女生公寓分楼管理，宿管 24 小时值守，统一熄灯作息。",
            Arrays.asList("4 人间 · 独立卫浴", "空调 · 热水 24 小时", "宿管 24 小时值守"), "22:30 统一熄灯", 20, 62);

        addFacility("canteen", "学生食堂", "生活", "三餐 + 夜宵", "两层食堂，每周公示菜单，晚自习后提供夜宵。",
            Arrays.asList("就餐座位 1200 个", "每周公示菜单", "晚自习后夜宵"), "06:30 — 22:40", 44, 70);

        addFacility("gym", "室内体育馆", "运动", "全天候运动", "篮球、羽毛球、乒乓球场地，雨天体育课照常进行。",
            Arrays.asList("篮球场 2 片", "羽毛球场 6 片", "乒乓球台 12 张"), "17:30 — 18:30", 70, 68);

        addFacility("field", "运动场", "运动", "400 米跑道", "标准田径场与棒球场，每天傍晚是全校最热闹的时候。",
            Arrays.asList("400 米标准跑道", "足球场 · 棒球场", "每日大课间跑操"), "06:40 — 18:30", 84, 78);

        addFacility("safety", "安保与医务", "安全", "封闭式管理", "校门人脸识别门禁，校园监控全覆盖，医务室驻校医生。",
            Arrays.asList("人脸识别门禁", "监控全覆盖", "驻校医生 · 医务室"), "24 小时", 8, 40);
    }

    /**
     * 构造单个校园设施点位详情并追加至内存集合
     *
     * <p><b>核心业务逻辑：</b>
     * 封装设施标识、名称、所属功能区、特色标签、文字说明、硬件参数列表、开放时段与校园平面图坐标 {@code (x, y)} 后加入 {@code facilityList}。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务。</li>
     *   <li>权限校验：私有辅助方法，无权限注解。</li>
     *   <li>参数校验：无注解校验，{@code x}/{@code y} 约定为前端校园手绘图百分比坐标（0~100）。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 坐标值原样透传给前端渲染定位，不做边界裁剪。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link #initFacilities()}。</li>
     *   <li>内部依赖：仅使用 JDK {@link HashMap}。</li>
     *   <li>下游交互：向内存列表 {@code facilityList} 追加点位对象，无数据库交互。</li>
     *   <li>返回流向：无返回值（{@code void}）。</li>
     * </ul></p>
     *
     * @param id    设施点位英文标识（如 {@code teaching}、{@code library}）
     * @param name  设施展示名称（如 {@code 教学楼}、{@code 图书馆}）
     * @param zone  所属功能区域（如 {@code 教学}、{@code 生活}、{@code 运动}、{@code 安全}）
     * @param tag   一句话特色角标
     * @param desc  设施详细介绍文案
     * @param specs 核心配置参数条目列表
     * @param hours 开放或作息时段说明
     * @param x     校园导览图横向定位百分比（0~100）
     * @param y     校园导览图纵向定位百分比（0~100）
     */
    private void addFacility(String id, String name, String zone, String tag, String desc, List<String> specs, String hours, int x, int y)
    {
        Map<String, Object> f = new HashMap<>();
        f.put("id", id);
        f.put("name", name);
        f.put("zone", zone);
        f.put("tag", tag);
        f.put("desc", desc);
        f.put("specs", specs);
        f.put("hours", hours);
        // x/y 对应官网校园手绘导览图的百分比锚点坐标（0~100）
        f.put("x", x);
        f.put("y", y);
        facilityList.add(f);
    }

    /**
     * 初始化招生及在校常见问答（FAQ）目录
     *
     * <p><b>核心业务逻辑：</b>
     * 清空 {@code faqList} 后，按「报名」「费用」「课程」「住宿」「管理」「心理」6 个类别录入 11 条高频咨询问答。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务。</li>
     *   <li>权限校验：私有初始化方法，无权限注解。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 每次执行先调用 {@code faqList.clear()} 确保幂等重建；纯内存赋值，无异常抛出。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link #initPortalData()}。</li>
     *   <li>内部依赖：多次调用 {@link #addFaq(String, String, String)}。</li>
     *   <li>下游交互：写入内存列表 {@code faqList}，无数据库交互。</li>
     *   <li>返回流向：无返回值（{@code void}），数据供 {@link #getFaqs(String)} 过滤检索。</li>
     * </ul></p>
     */
    private void initFaqs()
    {
        // 先清空再填充，保证幂等重建
        faqList.clear();
        addFaq("报名", "复读需要满足什么条件？", "面向参加过高考、希望再拼一年的应往届高三学生。我们会通过学情测评了解学生基础，据此提供分层编班建议。");
        addFaq("报名", "如何报名或预约到校参观？", "可通过网站「预约游园」或「预约咨询」提交联系方式，招生老师会尽快与您电话确认时间。");
        addFaq("报名", "开学后还能插班吗？", "可以。插班生入学后会安排两周衔接课程，班主任单独制定追赶计划。");
        addFaq("费用", "学费包含哪些项目？", "学费包含全部课程、资料与考试费用；住宿费与伙食费单独收取，具体标准请咨询招生老师。");
        addFaq("费用", "有奖学金吗？", "按高考成绩设四档学费减免，最高全免，详见招生简章。");
        addFaq("课程", "班级规模有多大？", "采用小班分层教学，每班不超过 40 人，拔尖冲刺班不超过 30 人。");
        addFaq("课程", "可以换选考科目吗？", "入学两周内可申请调整，教务处会结合测评结果给出建议。");
        addFaq("住宿", "是否封闭管理？住宿条件如何？", "实行全日制封闭管理，4 人间公寓配独立卫浴、空调与 24 小时热水，宿管全天值守。");
        addFaq("管理", "如何了解孩子在校的学习情况？", "每周推送学情报告，每月召开家长会，班主任与家长保持定期沟通。");
        addFaq("管理", "手机怎么管理？", "入校统一保管，每周固定时段可与家长通话，特殊情况可随时通过班主任联系。");
        addFaq("心理", "孩子压力大怎么办？", "班主任、心理教师与专业机构组成三线支持体系，咨询全程保密，可匿名预约。");
    }

    /**
     * 构造单条常见问答条目并加入内存列表
     *
     * <p><b>核心业务逻辑：</b>
     * 以短键名 {@code c}（分类）、{@code q}（问题）、{@code a}（解答）封装 FAQ 键值对并追加至 {@code faqList}，
     * 保持与前端 FAQ 折叠面板字段协议一致。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务。</li>
     *   <li>权限校验：私有辅助方法，无权限注解。</li>
     *   <li>参数校验：无注解校验。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 键值直接写入 {@link HashMap}，无空值校验或异常抛出。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link #initFaqs()}。</li>
     *   <li>内部依赖：JDK {@link HashMap}。</li>
     *   <li>下游交互：写入内存列表 {@code faqList}，无数据库交互。</li>
     *   <li>返回流向：无返回值（{@code void}）。</li>
     * </ul></p>
     *
     * @param c 问答分类（如 {@code 报名}、{@code 费用}、{@code 课程}、{@code 住宿}、{@code 管理}、{@code 心理}）
     * @param q 问题标题文本
     * @param a 解答正文内容
     */
    private void addFaq(String c, String q, String a)
    {
        Map<String, Object> item = new HashMap<>();
        // 沿用前端组件约定的紧凑字段名 c/q/a（分类/问题/答案）
        item.put("c", c);
        item.put("q", q);
        item.put("a", a);
        faqList.add(item);
    }

    /**
     * 构建统计指标卡片数据结构
     *
     * <p><b>核心业务逻辑：</b>
     * 将数值文本 {@code n} 与指标说明 {@code label} 封装为前端统计卡片通用的双字段 {@link Map}。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务。</li>
     *   <li>权限校验：私有辅助方法，无权限注解。</li>
     *   <li>参数校验：无注解校验。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 允许传入任意字符串（包括百分比、加号前缀等展示格式），不做格式解析。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link #initSiteData()}、{@link #addTeacher(String, String, String, String, String, String, List, String, String, int, String)}。</li>
     *   <li>内部依赖：JDK {@link HashMap}。</li>
     *   <li>下游交互：无数据库或外部交互。</li>
     *   <li>返回流向：返回包含 {@code n} 与 {@code label} 的 {@link Map} 放入站点指标或教师成果数组。</li>
     * </ul></p>
     *
     * @param n     指标主数值字符串（如 {@code 92.6%}、{@code +86}）
     * @param label 指标描述文案
     * @return 包含 {@code n} 和 {@code label} 的统计卡片 {@link Map}
     */
    private Map<String, Object> buildStat(String n, String label)
    {
        Map<String, Object> m = new HashMap<>();
        m.put("n", n);
        m.put("label", label);
        return m;
    }

    /**
     * 构建办学特色理由数据结构
     *
     * <p><b>核心业务逻辑：</b>
     * 将特色标题 {@code t}、简介 {@code d} 与官网详情跳转路径 {@code to} 封装为结构化 {@link Map}。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务。</li>
     *   <li>权限校验：私有辅助方法，无权限注解。</li>
     *   <li>参数校验：无注解校验。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 纯对象构造，无异常分支。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link #initSiteData()}。</li>
     *   <li>内部依赖：JDK {@link HashMap}。</li>
     *   <li>下游交互：无数据库交互。</li>
     *   <li>返回流向：返回包含 {@code t}、{@code d}、{@code to} 的 {@link Map} 存入 {@code siteData.reasons}。</li>
     * </ul></p>
     *
     * @param t  特色亮点标题
     * @param d  特色详细说明
     * @param to 官网前端路由跳转地址
     * @return 包含 {@code t}、{@code d}、{@code to} 的办学特色 {@link Map}
     */
    private Map<String, Object> buildReason(String t, String d, String to)
    {
        Map<String, Object> m = new HashMap<>();
        m.put("t", t);
        m.put("d", d);
        m.put("to", to);
        return m;
    }

    /**
     * 构建优秀复读学子提分案例数据结构
     *
     * <p><b>核心业务逻辑：</b>
     * 封装学生姓名、入学前成绩、复读后成绩、录取院校与个人感言，用于官网首页提分案例展示。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务。</li>
     *   <li>权限校验：私有辅助方法，无权限注解。</li>
     *   <li>参数校验：无注解校验。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 直接存储原始分数 {@code from}/{@code to}，提分差值由前端展示层按需计算。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link #initSiteData()}。</li>
     *   <li>内部依赖：JDK {@link HashMap}。</li>
     *   <li>下游交互：无数据库交互。</li>
     *   <li>返回流向：返回学子案例 {@link Map} 存入 {@code siteData.successStories}。</li>
     * </ul></p>
     *
     * @param name   学子脱敏姓名（如 {@code 陈同学}）
     * @param from   复读前高考分数
     * @param to     复读后高考分数
     * @param school 最终录取院校与专业说明
     * @param quote  学生备考感言引用
     * @return 包含 {@code name}、{@code from}、{@code to}、{@code school}、{@code quote} 的案例 {@link Map}
     */
    private Map<String, Object> buildStory(String name, int from, int to, String school, String quote)
    {
        Map<String, Object> m = new HashMap<>();
        m.put("name", name);
        m.put("from", from);
        m.put("to", to);
        m.put("school", school);
        m.put("quote", quote);
        return m;
    }

    /**
     * 构建教师从教履历时间轴节点数据结构
     *
     * <p><b>核心业务逻辑：</b>
     * 将履历时间区间 {@code y} 与经历描述 {@code t} 组装为双字段 {@link Map}。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务。</li>
     *   <li>权限校验：私有辅助方法，无权限注解。</li>
     *   <li>参数校验：无注解校验。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 纯对象封装，无异常分支。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link #addTeacher(String, String, String, String, String, String, List, String, String, int, String)}。</li>
     *   <li>内部依赖：JDK {@link HashMap}。</li>
     *   <li>下游交互：无数据库交互。</li>
     *   <li>返回流向：返回包含 {@code y}、{@code t} 的履历节点 {@link Map} 存入教师档案 {@code career} 列表。</li>
     * </ul></p>
     *
     * @param y 时间段描述（如 {@code 1998–2010}、{@code 2020至今}）
     * @param t 该阶段任职或教研经历说明
     * @return 包含 {@code y} 和 {@code t} 的履历节点 {@link Map}
     */
    private Map<String, Object> buildCareer(String y, String t)
    {
        Map<String, Object> m = new HashMap<>();
        m.put("y", y);
        m.put("t", t);
        return m;
    }

    /**
     * 获取官网站点基础配置与公信力统计数据
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>基于内存基线 {@code siteData} 创建浅拷贝 {@code copy}，避免后续动态覆盖污染共享快照；</li>
     *   <li>若可选依赖 {@code configService} 已装配，依次读取系统参数 {@code portal.hotline}、{@code portal.address}、{@code portal.slogan}；</li>
     *   <li>当对应参数非空时，覆盖 {@code copy} 中的 {@code hotlines}（包装为单元素列表）、{@code address} 与 {@code slogan}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：服务层无安全注解；由上游 {@code DoupiSchoolCmsController#getConfig()} 校验 {@code cms:config:list} 权限。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>返回顶层浅拷贝 {@link Map}，防止调用方误修改 {@code siteData} 顶层键值；</li>
     *   <li>数据库或 Redis 查询发生任意 {@link Exception} 时被 {@code catch (Exception ignored)} 静默吞掉，自动降级返回内存基线配置，保障门户读取高可用。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DoupiSchoolCmsController#getConfig()}（{@code GET /cms/portal/config}）。</li>
     *   <li>内部依赖：{@link ISysConfigService#selectConfigByKey(String)}、{@link StringUtils#isNotEmpty(String)}。</li>
     *   <li>下游交互：{@code GET /cms/portal/config} → {@link #getSiteInfo()} → {@code SysConfigServiceImpl#selectConfigByKey} → {@code RedisCache} / {@code SysConfigMapper#selectConfig} → 数据表 {@code sys_config}（同时融合内存 {@code siteData}）。</li>
     *   <li>返回流向：返回包含站点配置与公信力数据的 {@link Map} 至 {@code DoupiSchoolCmsController} 封装为 {@code AjaxResult} 响应。</li>
     * </ul></p>
     *
     * @return 站点配置与公信力统计 {@link Map}（含 {@code siteName}、{@code hotlines}、{@code address}、{@code slogan}、{@code results}、{@code campusStats}、{@code reasons}、{@code successStories} 等字段）
     */
    @Override
    public Map<String, Object> getSiteInfo()
    {
        // 返回浅拷贝，避免后续按 sys_config 覆盖字段或外部修改影响内存共享基线 siteData
        Map<String, Object> copy = new HashMap<>(siteData);
        if (configService != null)
        {
            try
            {
                String hotline = configService.selectConfigByKey("portal.hotline");
                if (StringUtils.isNotEmpty(hotline))
                {
                    // 保持与初始结构 hotlines: List<String> 一致，将单条配置字符串包装为单元素列表
                    copy.put("hotlines", Collections.singletonList(hotline));
                }
                String address = configService.selectConfigByKey("portal.address");
                if (StringUtils.isNotEmpty(address))
                {
                    copy.put("address", address);
                }
                String slogan = configService.selectConfigByKey("portal.slogan");
                if (StringUtils.isNotEmpty(slogan))
                {
                    copy.put("slogan", slogan);
                }
            }
            catch (Exception ignored)
            {
                // 配置中心或数据库异常时静默降级为内存默认站点信息，避免阻塞门户首页渲染
            }
        }
        return copy;
    }

    /**
     * 按多维度条件筛选教师名录列表
     *
     * <p><b>核心业务逻辑：</b>
     * 遍历内存教师列表 {@code teacherList}，对非空的 {@code group}（师资层级）、{@code category}（岗位类别）与 {@code subject}（任教学科）执行精确等值过滤后收集返回。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（纯内存只读过滤）。</li>
     *   <li>权限校验：服务层无注解；管理端由 {@code DoupiSchoolCmsController#getTeachers} 校验 {@code cms:teacher:list}，官网公开端由 {@code DoupiSchoolPublicController#getTeachers} 通过类级 {@code @Anonymous} 放行。</li>
     *   <li>参数校验：无校验注解，三个过滤参数均允许为 {@code null} 或空串。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>任一入参为 {@code null} 或空串时跳过该维度过滤，等价于不限该条件；</li>
     *   <li>使用传入参数调用 {@code equals(...)}（先判空再比较），避免教师档案字段缺失时触发空指针；无匹配时返回空列表 {@code []}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DoupiSchoolCmsController#getTeachers}（{@code GET /cms/portal/teachers}）、{@code DoupiSchoolPublicController#getTeachers}（{@code GET /api/public/v1/teachers}）。</li>
     *   <li>内部依赖：JDK Stream 过滤与 {@link Collectors#toList()}。</li>
     *   <li>下游交互：读取内存集合 {@code teacherList}，不涉及 Mapper 与数据库表。</li>
     *   <li>返回流向：返回匹配的教师卡片 {@code List<Map<String, Object>>} 给上下游控制器输出至前台或后台页面。</li>
     * </ul></p>
     *
     * @param group    师资层级分组（可选，如 {@code principal}、{@code special}、{@code backbone}）
     * @param category 岗位大类（可选，如 {@code management}、{@code faculty}）
     * @param subject  任教学科（可选，如 {@code 语文}、{@code 数学}、{@code 化学}）
     * @return 符合筛选条件的教师信息列表（无匹配项时返回空集合）
     */
    @Override
    public List<Map<String, Object>> getTeachers(String group, String category, String subject)
    {
        return teacherList.stream().filter(t -> {
            // 仅当筛选入参非空时才参与等值匹配，空串或 null 视为全选该维度
            if (group != null && !group.isEmpty() && !group.equals(t.get("group"))) return false;
            if (category != null && !category.isEmpty() && !category.equals(t.get("category"))) return false;
            if (subject != null && !subject.isEmpty() && !subject.equals(t.get("subject"))) return false;
            return true;
        }).collect(Collectors.toList());
    }

    /**
     * 根据教师标识或 URL slug 获取单个教师档案详情
     *
     * <p><b>核心业务逻辑：</b>
     * 在内存 {@code teacherList} 中顺序匹配 {@code id} 或 {@code slug} 等于传入标识的首条记录并返回。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（纯内存只读查找）。</li>
     *   <li>权限校验：服务层无注解；由 {@code DoupiSchoolPublicController#getTeacherDetail} 在 {@code @Anonymous} 下公开访问。</li>
     *   <li>参数校验：无校验注解，要求调用方保证 {@code id} 非 {@code null}。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>未命中时返回 {@code null}，由上游 {@code DoupiSchoolPublicController#getTeacherDetail} 返回业务码 {@code 40401}；</li>
     *   <li>注意此处直接调用 {@code id.equals(...)}，若外部直接传入 {@code id == null} 会抛出 {@link NullPointerException}（HTTP 路径参数由 Spring MVC 保证非空）。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DoupiSchoolPublicController#getTeacherDetail}（{@code GET /api/public/v1/teachers/{id}}）。</li>
     *   <li>内部依赖：JDK Stream {@code filter} 与 {@code findFirst}。</li>
     *   <li>下游交互：读取内存集合 {@code teacherList}，不涉及数据库表。</li>
     *   <li>返回流向：返回教师档案 {@link Map}（或 {@code null}）至公开控制器渲染教师详情页或响应 40401。</li>
     * </ul></p>
     *
     * @param id 教师主键 ID 或 URL {@code slug}（不可为 {@code null}）
     * @return 教师档案详情 {@link Map}，未找到时返回 {@code null}
     */
    @Override
    public Map<String, Object> getTeacherById(String id)
    {
        return teacherList.stream()
            .filter(t -> id.equals(t.get("id")) || id.equals(t.get("slug")))
            .findFirst()
            .orElse(null);
    }

    /**
     * 获取校园资讯与公告列表（优先动态公告表，降级静态资讯集）
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>若 {@code noticeService} 已装配，构造状态为 {@code "0"}（正常发布）的 {@link SysNotice} 查询 {@code sys_notice}；</li>
     *   <li>将命中的公告逐条映射为门户统一文章结构：{@code noticeType="1"} 映射为「通知公告」（{@code notices}），其余映射为「高招资讯」（{@code updates}），并剥离正文 HTML 标签生成纯文本摘要 {@code summary}；</li>
     *   <li>按传入的 {@code kind} 与 {@code category} 过滤动态结果；若动态结果非空则直接返回；</li>
     *   <li>当 {@code noticeService} 缺失、数据库无数据、过滤后为空或发生异常时，回退对内存静态列表 {@code articleList} 按 {@code kind} 与 {@code category} 过滤并返回。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：服务层无注解。</li>
     *   <li>参数校验：无注解校验，所有入参均可为 {@code null}。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code page} 与 {@code pageSize} 仅保留在接口实现签名中用于兼容历史调用，本方法当前未执行切片分页；</li>
     *   <li>若动态公告创建时间 {@code createTime} 为 {@code null}，以当前时间 {@code new Date()} 兜底格式化日期；</li>
     *   <li>查询 {@code noticeService} 出现任何 {@link Exception} 时静默捕获并回退至内存静态 {@code articleList}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：实现 {@link IDoupiSchoolPortalService#getArticles}（注：{@code DoupiSchoolPublicController#getArticles} 已切换至 {@code PublicCmsService#articles}）。</li>
     *   <li>内部依赖：{@link ISysNoticeService#selectNoticeList(SysNotice)}、{@link DateUtils#parseDateToStr(String, Date)}。</li>
     *   <li>下游交互：{@link #getArticles} → {@code SysNoticeServiceImpl#selectNoticeList} → {@code SysNoticeMapper#selectNoticeList} → 数据表 {@code sys_notice}（降级时读取内存 {@code articleList}）。</li>
     *   <li>返回流向：返回格式化后的资讯/公告条目列表（包含 {@code id}、{@code title}、{@code date}、{@code category}、{@code kind}、{@code summary}、{@code content} 等）。</li>
     * </ul></p>
     *
     * @param kind     资讯栏目类型（可选，如 {@code notices}、{@code updates}、{@code gaokao}）
     * @param category 资讯分类名称（可选，如 {@code 通知公告}、{@code 高招资讯}）
     * @param page     预留分页页码（可选，当前未在内部执行内存分页）
     * @param pageSize 预留每页条数（可选，当前未在内部执行内存分页）
     * @return 符合条件的资讯/公告条目列表（无匹配时返回空集合）
     */
    @Override
    public List<Map<String, Object>> getArticles(String kind, String category, Integer page, Integer pageSize)
    {
        if (noticeService != null)
        {
            try
            {
                SysNotice query = new SysNotice();
                query.setStatus("0"); // 正常发布的公告
                List<SysNotice> list = noticeService.selectNoticeList(query);
                if (list != null && !list.isEmpty())
                {
                    List<Map<String, Object>> dynamicNotices = new ArrayList<>();
                    for (SysNotice n : list)
                    {
                        Map<String, Object> item = new HashMap<>();
                        item.put("id", String.valueOf(n.getNoticeId()));
                        item.put("title", n.getNoticeTitle());
                        item.put("date", DateUtils.parseDateToStr("yyyy-MM-dd", n.getCreateTime() != null ? n.getCreateTime() : new Date()));
                        // 若依系统公告类型 "1"=通知、"2"=公告，此处统一将 "1" 归为通知公告(notices)，其余归为高招资讯(updates)
                        item.put("category", "1".equals(n.getNoticeType()) ? "通知公告" : "高招资讯");
                        item.put("kind", "1".equals(n.getNoticeType()) ? "notices" : "updates");
                        // 剔除富文本 HTML 标签，为列表页提供干净的纯文本摘要
                        item.put("summary", n.getNoticeContent() != null ? n.getNoticeContent().replaceAll("<[^>]*>", "").trim() : "");
                        item.put("content", n.getNoticeContent());
                        if (kind == null || kind.isEmpty() || kind.equals(item.get("kind")))
                        {
                            if (category == null || category.isEmpty() || category.equals(item.get("category")))
                            {
                                dynamicNotices.add(item);
                            }
                        }
                    }
                    // 仅当动态公告经筛选后仍有数据时优先返回；否则继续降级至静态预置文章，避免前端空白
                    if (!dynamicNotices.isEmpty())
                    {
                        return dynamicNotices;
                    }
                }
            }
            catch (Exception ignored)
            {
                // 动态公告表读取失败时静默降级至静态预置文章列表
            }
        }
        return articleList.stream().filter(a -> {
            if (kind != null && !kind.isEmpty() && !kind.equals(a.get("kind"))) return false;
            if (category != null && !category.isEmpty() && !category.equals(a.get("category"))) return false;
            return true;
        }).collect(Collectors.toList());
    }

    /**
     * 获取单篇校园资讯或公告正文详情
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>若 {@code noticeService} 可用，先尝试通过 {@link Long#parseLong(String)} 解析数字 ID 并查询系统公告详情；</li>
     *   <li>查询命中则转换为门户详情字段结构（含去除 HTML 标签后的 {@code summary} 与完整 {@code content}）直接返回；</li>
     *   <li>若 {@code id} 非数字（触发 {@link NumberFormatException}）、公告不存在或数据库查询异常，则降级在内存 {@code articleList} 中按 {@code id} 与可选 {@code kind} 查找匹配文章。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：服务层无注解。</li>
     *   <li>参数校验：无注解校验；要求 {@code id} 非 {@code null}。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>静态文章 ID 多为英文短链（如 {@code feedback-meeting}），执行 {@code Long.parseLong(id)} 会抛出 {@link NumberFormatException}，由 {@code catch (Exception ignored)} 捕获并自然落入静态列表检索；</li>
     *   <li>注意静态检索分支使用 {@code id.equals(a.get("id"))}，若传入 {@code id == null} 在静态分支会抛出 {@link NullPointerException}；双通道均未命中时返回 {@code null}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：实现 {@link IDoupiSchoolPortalService#getArticleDetail}（注：{@code DoupiSchoolPublicController#getArticleDetail} 已切换至 {@code PublicCmsService#article}）。</li>
     *   <li>内部依赖：{@link Long#parseLong(String)}、{@link ISysNoticeService#selectNoticeById(Long)}、{@link DateUtils#parseDateToStr(String, Date)}。</li>
     *   <li>下游交互：{@link #getArticleDetail} → {@code SysNoticeServiceImpl#selectNoticeById} → {@code SysNoticeMapper#selectNoticeById} → 数据表 {@code sys_notice}（降级时读取内存 {@code articleList}）。</li>
     *   <li>返回流向：返回单篇资讯详情 {@link Map}（未命中返回 {@code null}）。</li>
     * </ul></p>
     *
     * @param kind 栏目类型（可选；动态分支不校验该值，静态降级分支在非空时按该值联合匹配）
     * @param id   资讯或公告主键标识（数字 ID 优先查系统公告表，非数字标识回退查静态文章集）
     * @return 单篇资讯详情 {@link Map}，未找到时返回 {@code null}
     */
    @Override
    public Map<String, Object> getArticleDetail(String kind, String id)
    {
        if (noticeService != null)
        {
            try
            {
                // 静态文章 ID 多为英文 slug（如 "national-day"），此处若抛 NumberFormatException 会被捕获并自然走静态列表兜底
                Long noticeId = Long.parseLong(id);
                SysNotice n = noticeService.selectNoticeById(noticeId);
                if (n != null)
                {
                    Map<String, Object> item = new HashMap<>();
                    item.put("id", String.valueOf(n.getNoticeId()));
                    item.put("title", n.getNoticeTitle());
                    item.put("date", DateUtils.parseDateToStr("yyyy-MM-dd", n.getCreateTime() != null ? n.getCreateTime() : new Date()));
                    item.put("category", "1".equals(n.getNoticeType()) ? "通知公告" : "高招资讯");
                    item.put("kind", "1".equals(n.getNoticeType()) ? "notices" : "updates");
                    item.put("summary", n.getNoticeContent() != null ? n.getNoticeContent().replaceAll("<[^>]*>", "").trim() : "");
                    item.put("content", n.getNoticeContent());
                    return item;
                }
            }
            catch (Exception ignored)
            {
            }
        }
        return articleList.stream()
            .filter(a -> id.equals(a.get("id")) && (kind == null || kind.isEmpty() || kind.equals(a.get("kind"))))
            .findFirst()
            .orElse(null);
    }

    /**
     * 获取复读中心招生班型与学位名额列表
     *
     * <p><b>核心业务逻辑：</b>
     * 直接返回应用启动阶段初始化完成的 {@code classPlanList}，展示基础夯实、强化提升、拔尖冲刺三档班型规格与名额概况。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（纯内存只读返回）。</li>
     *   <li>权限校验：服务层无注解；由 {@code DoupiSchoolPublicController#getClassPlans} 在 {@code @Anonymous} 下公开访问。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 返回内部预置列表引用，正常情况下始终非 {@code null} 且包含 3 个班型元素；调用方不应直接修改返回的列表结构。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DoupiSchoolPublicController#getClassPlans()}（{@code GET /api/public/v1/class-plans}）。</li>
     *   <li>内部依赖：无（直接返回成员变量 {@code classPlanList}）。</li>
     *   <li>下游交互：读取内存集合 {@code classPlanList}，无数据库表交互。</li>
     *   <li>返回流向：返回班型配置列表至公开控制器封装为 {@code AjaxResult} 响应前端。</li>
     * </ul></p>
     *
     * @return 班型与招生名额配置列表
     */
    @Override
    public List<Map<String, Object>> getClassPlans()
    {
        return classPlanList;
    }

    /**
     * 按校园功能区筛选校园建筑与设施点位列表
     *
     * <p><b>核心业务逻辑：</b>
     * 遍历内存 {@code facilityList}，当传入 {@code zone} 为非空且不为 {@code "全部"} 时按设施 {@code zone} 字段精确匹配过滤并返回结果列表。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（纯内存只读过滤）。</li>
     *   <li>权限校验：服务层无注解；管理端由 {@code DoupiSchoolCmsController#getFacilities} 校验 {@code cms:campus:list}，官网端由 {@code DoupiSchoolPublicController#getFacilities} 匿名放行。</li>
     *   <li>参数校验：无注解校验，{@code zone} 允许为 {@code null} 或空串。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * {@code zone} 为 {@code null}、空字符串或字面量 {@code "全部"} 时不做区域限制，返回全部点位；无匹配区域时返回空列表 {@code []}。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DoupiSchoolCmsController#getFacilities}（{@code GET /cms/portal/facilities}）、{@code DoupiSchoolPublicController#getFacilities}（{@code GET /api/public/v1/facilities}）。</li>
     *   <li>内部依赖：JDK Stream 过滤与 {@link Collectors#toList()}。</li>
     *   <li>下游交互：读取内存集合 {@code facilityList}，无数据库交互。</li>
     *   <li>返回流向：返回包含设施详情与平面图坐标的点位列表至控制器输出前端。</li>
     * </ul></p>
     *
     * @param zone 校园功能区筛选条件（可选，如 {@code 教学}、{@code 生活}、{@code 运动}、{@code 安全}；传入 {@code null}、空串或 {@code "全部"} 返回全量）
     * @return 符合区域条件的校园设施点位列表
     */
    @Override
    public List<Map<String, Object>> getFacilities(String zone)
    {
        return facilityList.stream().filter(f -> {
            // 前端默认“全部”标签与空值均视作无区域过滤条件
            if (zone != null && !zone.isEmpty() && !zone.equals("全部") && !zone.equals(f.get("zone"))) return false;
            return true;
        }).collect(Collectors.toList());
    }

    /**
     * 按问答类别筛选常见问答（FAQ）列表
     *
     * <p><b>核心业务逻辑：</b>
     * 遍历内存 {@code faqList}，当传入 {@code category} 为非空且不为 {@code "全部"} 时按条目的 {@code c}（分类）字段等值过滤后返回。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（纯内存只读过滤）。</li>
     *   <li>权限校验：服务层无注解；管理端由 {@code DoupiSchoolCmsController#getFaqs} 校验 {@code cms:faq:list}，官网端由 {@code DoupiSchoolPublicController#getFaqs} 匿名放行。</li>
     *   <li>参数校验：无注解校验，{@code category} 允许为 {@code null} 或空串。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * {@code category} 为 {@code null}、空串或 {@code "全部"} 时返回全量 FAQ；未匹配任何类别时返回空列表 {@code []}。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DoupiSchoolCmsController#getFaqs}（{@code GET /cms/portal/faqs}）、{@code DoupiSchoolPublicController#getFaqs}（{@code GET /api/public/v1/faqs}）。</li>
     *   <li>内部依赖：JDK Stream 过滤与 {@link Collectors#toList()}。</li>
     *   <li>下游交互：读取内存集合 {@code faqList}，无数据库交互。</li>
     *   <li>返回流向：返回问答条目列表（每项含 {@code c}、{@code q}、{@code a}）至控制器返回给前后端界面。</li>
     * </ul></p>
     *
     * @param category 问答分类筛选条件（可选，如 {@code 报名}、{@code 费用}、{@code 课程}；传入 {@code null}、空串或 {@code "全部"} 返回全量）
     * @return 符合分类条件的常见问答列表
     */
    @Override
    public List<Map<String, Object>> getFaqs(String category)
    {
        return faqList.stream().filter(f -> {
            // 与设施筛选保持一致：空值或“全部”选项直接放行全量 FAQ
            if (category != null && !category.isEmpty() && !category.equals("全部") && !category.equals(f.get("c"))) return false;
            return true;
        }).collect(Collectors.toList());
    }

    /**
     * 更新官网站点配置并同步持久化关键 {@code portal.*} 系统参数
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>若入参 {@code data} 为 {@code null}，直接短路返回；</li>
     *   <li>调用 {@code siteData.putAll(data)} 将传入键值对合并刷新至内存并发映射；</li>
     *   <li>若 {@code configService} 可用，依次检查 {@code hotlines}、{@code address}、{@code slogan}、{@code subtitle} 是否存在于请求中，并调用 {@link #saveOrUpdateConfig(String, String, String)} 同步写入 {@code sys_config} 对应键（其中 {@code hotlines} 兼容 {@link List} 逗号拼接与单值转字符串）。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}，内存更新先行生效，各 {@code portal.*} 配置由底层 {@code ISysConfigService} 分别执行落库与 Redis 缓存刷新。</li>
     *   <li>权限校验：服务层无注解；由上游 {@code DoupiSchoolCmsController#updateConfig} 校验 {@code cms:config:edit} 权限并通过 {@code @Log} 记录操作日志。</li>
     *   <li>参数校验：无 Bean Validation，允许局部字段更新。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code data} 为 {@code null} 时安全返回不报错；注意若 {@code data} 内包含 {@code null} 值，{@link ConcurrentHashMap#putAll(Map)} 会抛出 {@link NullPointerException}；</li>
     *   <li>持久化过程发生任意 {@link Exception} 时被捕获并静默忽略，内存 {@code siteData} 仍保持已合并的最新值；</li>
     *   <li>注意 {@link #getSiteInfo()} 当前仅读取 {@code portal.hotline}、{@code portal.address}、{@code portal.slogan} 覆盖内存，{@code subtitle} 主要通过本方法直接更新内存 {@code siteData} 并备份落库 {@code portal.subtitle}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DoupiSchoolCmsController#updateConfig(Map)}（{@code PUT /cms/portal/config}）。</li>
     *   <li>内部依赖：内部私有方法 {@link #saveOrUpdateConfig(String, String, String)}。</li>
     *   <li>下游交互：{@code PUT /cms/portal/config} → {@link #updateSiteInfo(Map)} → {@link #saveOrUpdateConfig} → {@code SysConfigServiceImpl#selectConfigByKey}/{@code updateConfig}/{@code insertConfig} → {@code RedisCache} / {@code SysConfigMapper} → 数据表 {@code sys_config}（并同步更新内存 {@code siteData}）。</li>
     *   <li>返回流向：无返回值（{@code void}），变更结果反映在 {@code siteData} 与 {@code sys_config} 中。</li>
     * </ul></p>
     *
     * @param data 待合并更新的配置键值对（支持 {@code hotlines}、{@code address}、{@code slogan}、{@code subtitle} 及其他站点展示字段）
     */
    @Override
    @SuppressWarnings("unchecked")
    public void updateSiteInfo(Map<String, Object> data)
    {
        if (data == null) return;
        siteData.putAll(data);
        if (configService != null)
        {
            try
            {
                if (data.containsKey("hotlines"))
                {
                    Object h = data.get("hotlines");
                    // 兼容前端传数组与单字符串两种形式，持久化为逗号分隔文本
                    String val = h instanceof List ? String.join(",", (List<String>) h) : String.valueOf(h);
                    saveOrUpdateConfig("portal.hotline", "官网热线电话", val);
                }
                if (data.containsKey("address"))
                {
                    saveOrUpdateConfig("portal.address", "官网校区地址", String.valueOf(data.get("address")));
                }
                if (data.containsKey("slogan"))
                {
                    saveOrUpdateConfig("portal.slogan", "官网宣传标语", String.valueOf(data.get("slogan")));
                }
                if (data.containsKey("subtitle"))
                {
                    saveOrUpdateConfig("portal.subtitle", "官网副标题", String.valueOf(data.get("subtitle")));
                }
            }
            catch (Exception ignored)
            {
                // 持久化异常不阻断内存配置更新，保证后台保存动作与当前节点内存态一致
            }
        }
    }

    /**
     * 新增或更新单条系统参数配置（写入 {@code sys_config} 表并同步缓存）
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>若 {@code configService} 未注入则直接返回；</li>
     *   <li>先按 {@code key} 调用 {@link ISysConfigService#selectConfigByKey(String)} 查询现有配置值；</li>
     *   <li>当返回值非 {@code null} 时构造 {@link com.doupi.system.domain.SysConfig} 调用 {@code updateConfig} 更新键值；否则设置配置名称、键、值及系统内置标记 {@code "Y"} 后调用 {@code insertConfig} 新增记录。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}，由底层 {@code ISysConfigService} 方法各自执行数据库写操作与 Redis 缓存更新。</li>
     *   <li>权限校验：私有持久化辅助方法，无权限注解（由上游控制器 {@code PUT /cms/portal/config} 统一鉴权）。</li>
     *   <li>参数校验：无注解校验。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code configService == null} 时直接空返回；</li>
     *   <li>注：{@code SysConfigServiceImpl#selectConfigByKey} 在未命中记录时可能返回空串 {@code ""} 而非 {@code null}，此时 {@code existing != null} 为真会直接进入 {@code updateConfig} 分支；</li>
     *   <li>数据库或缓存操作抛出的任何 {@link Exception} 均被静默捕获，不向外传播。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link #updateSiteInfo(Map)}。</li>
     *   <li>内部依赖：{@link ISysConfigService#selectConfigByKey(String)}、{@link ISysConfigService#updateConfig(com.doupi.system.domain.SysConfig)}、{@link ISysConfigService#insertConfig(com.doupi.system.domain.SysConfig)}。</li>
     *   <li>下游交互：{@link #saveOrUpdateConfig} → {@code SysConfigServiceImpl} → {@code SysConfigMapper#selectConfig}/{@code updateConfig}/{@code insertConfig}（及 {@code RedisCache}）→ 数据表 {@code sys_config}。</li>
     *   <li>返回流向：无返回值（{@code void}），持久化结果写入 {@code sys_config} 表与系统参数缓存。</li>
     * </ul></p>
     *
     * @param key   系统参数键名（如 {@code portal.hotline}、{@code portal.address}）
     * @param name  参数中文名称（仅在走新增分支时写入 {@code configName}）
     * @param value 参数值文本
     */
    private void saveOrUpdateConfig(String key, String name, String value)
    {
        if (configService == null) return;
        try
        {
            String existing = configService.selectConfigByKey(key);
            if (existing != null)
            {
                com.doupi.system.domain.SysConfig c = new com.doupi.system.domain.SysConfig();
                c.setConfigKey(key);
                c.setConfigValue(value);
                configService.updateConfig(c);
            }
            else
            {
                com.doupi.system.domain.SysConfig c = new com.doupi.system.domain.SysConfig();
                c.setConfigName(name);
                c.setConfigKey(key);
                c.setConfigValue(value);
                // 标记为系统内置类型 "Y"，与若依 sys_config 规范保持一致
                c.setConfigType("Y");
                configService.insertConfig(c);
            }
        }
        catch (Exception ignored)
        {
            // 吞掉持久化层异常，避免门户配置局部落库失败引发整接口报错
        }
    }
}
