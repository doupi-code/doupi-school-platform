package com.doupi.recruit.controller;

import java.text.SimpleDateFormat;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import com.doupi.common.annotation.Anonymous;
import com.doupi.common.core.controller.BaseController;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.utils.StringUtils;
import com.doupi.recruit.domain.DoupiRecruitAppointment;
import com.doupi.recruit.service.IDoupiRecruitAppointmentService;
import com.doupi.recruit.service.IDoupiSchoolPortalService;

/**
 * 汉外华襄复读中心 - 官方网站公共门户网关 Controller
 * 路由前缀: /api/public/v1
 * 
 * 免登录开放给前台访客浏览与提交预约线索，具备实时数据库交互能力。
 * 
 * @author doupi
 */
@Anonymous
@RestController
@RequestMapping("/api/public/v1")
@CrossOrigin(origins = "*")
public class DoupiSchoolPublicController extends BaseController
{
    private static final Logger log = LoggerFactory.getLogger(DoupiSchoolPublicController.class);

    @Autowired
    private com.doupi.cms.service.PublicCmsService publicContent;

    @Autowired
    private IDoupiSchoolPortalService portalService;

    @Autowired
    private IDoupiRecruitAppointmentService appointmentService;

    /**
     * 1. 获取站点设置、公信力数字、联系方式
     * GET /api/public/v1/site
     */
    @GetMapping("/site")
    public AjaxResult getSite()
    {
        return AjaxResult.success(publicContent.site().get("config"));
    }

    /**
     * 2. 提交访校/咨询预约
     * POST /api/public/v1/bookings
     */
    @PostMapping("/bookings")
    public AjaxResult submitBooking(@RequestBody Map<String, Object> req)
    {
        throw new com.doupi.common.exception.ServiceException("预约入口已升级，请使用学校小程序本人预约", 410);
    }

    /**
     * 3. 手机号查询预约进度与核销凭证
     * GET /api/public/v1/bookings/query?phone=xxx
     */
    @GetMapping("/bookings/query")
    public AjaxResult queryBookings(@RequestParam("phone") String phone)
    {
        throw new com.doupi.common.exception.ServiceException("手机号不能作为查单凭证，请使用本人预约", 410);
    }

    /**
     * 4. 师资名录与团队列表
     * GET /api/public/v1/teachers?group=&category=&subject=
     */
    @GetMapping("/teachers")
    public AjaxResult getTeachers(@RequestParam(value = "group", required = false) String group,
                                  @RequestParam(value = "category", required = false) String category,
                                  @RequestParam(value = "subject", required = false) String subject)
    {
        return AjaxResult.success(portalService.getTeachers(group, category, subject));
    }

    /**
     * 5. 教师档案详情
     * GET /api/public/v1/teachers/{id}
     */
    @GetMapping("/teachers/{id}")
    public AjaxResult getTeacherDetail(@PathVariable("id") String id)
    {
        Map<String, Object> teacher = portalService.getTeacherById(id);
        if (teacher == null)
        {
            return AjaxResult.error(40401, "未找到该教师档案");
        }
        return AjaxResult.success(teacher);
    }

    /**
     * 6. 校园资讯/公告列表
     * GET /api/public/v1/articles?kind=&category=&page=&pageSize=
     */
    @GetMapping("/articles")
    public AjaxResult getArticles(@RequestParam(value = "kind", required = false) String kind,
                                  @RequestParam(value = "category", required = false) String category,
                                  @RequestParam(value = "page", defaultValue = "1") Integer page,
                                  @RequestParam(value = "pageSize", defaultValue = "20") Integer pageSize)
    {
        return AjaxResult.success(publicContent.articles(kind == null ? "updates" : kind, 0, Math.min(pageSize == null ? 20 : pageSize, 50)).get("items"));
    }

    /**
     * 7. 资讯/公告正文详情
     * GET /api/public/v1/articles/{kind}/{id}
     */
    @GetMapping("/articles/{kind}/{id}")
    public AjaxResult getArticleDetail(@PathVariable("kind") String kind,
                                       @PathVariable("id") String id)
    {
        Map<String, Object> article = publicContent.article(Long.parseLong(id));
        if (article == null)
        {
            return AjaxResult.error(40401, "未找到该资讯或公告");
        }
        return AjaxResult.success(article);
    }

    /**
     * 8. 班型设置与名额查询
     * GET /api/public/v1/class-plans
     */
    @GetMapping("/class-plans")
    public AjaxResult getClassPlans()
    {
        return AjaxResult.success(portalService.getClassPlans());
    }

    /**
     * 9. 校园设施建筑与点位
     * GET /api/public/v1/facilities?zone=
     */
    @GetMapping("/facilities")
    public AjaxResult getFacilities(@RequestParam(value = "zone", required = false) String zone)
    {
        return AjaxResult.success(portalService.getFacilities(zone));
    }

    /**
     * 10. 常见问题 FAQ
     * GET /api/public/v1/faqs?category=
     */
    @GetMapping("/faqs")
    public AjaxResult getFaqs(@RequestParam(value = "category", required = false) String category)
    {
        return AjaxResult.success(portalService.getFaqs(category));
    }
}
