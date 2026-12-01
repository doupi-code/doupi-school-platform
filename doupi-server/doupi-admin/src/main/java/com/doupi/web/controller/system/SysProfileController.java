package com.doupi.web.controller.system;

import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import com.doupi.common.annotation.Log;
import com.doupi.common.config.DoupiConfig;
import com.doupi.common.core.controller.BaseController;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.core.domain.entity.SysUser;
import com.doupi.common.core.domain.model.LoginUser;
import com.doupi.common.enums.BusinessType;
import com.doupi.common.utils.DateUtils;
import com.doupi.common.utils.SecurityUtils;
import com.doupi.common.utils.StringUtils;
import com.doupi.common.utils.file.FileUploadUtils;
import com.doupi.common.utils.file.FileUtils;
import com.doupi.common.utils.file.MimeTypeUtils;
import com.doupi.framework.web.service.TokenService;
import com.doupi.system.service.ISysUserService;

/**
 * 个人中心业务处理控制器
 *
 * <p>所属分层：Controller（Web 控制层）</p>
 * <p>所属模块：doupi-admin（系统管理 Web 接口模块）</p>
 * <p>核心职责：提供当前登录用户个人信息的查看、基本资料修改（邮箱/手机号/性别）、登录密码重置以及用户头像上传与历史头像清理接口，并同步刷新 Redis 登录令牌缓存中的用户信息。</p>
 * <p>核心依赖组件：
 * <ul>
 *   <li>{@link BaseController}：提供登录态对象 {@link LoginUser} 获取（{@code getLoginUser}）及统一响应构造（{@code success} / {@code error}）；</li>
 *   <li>{@link ISysUserService}：用户业务接口（默认实现为 {@code SysUserServiceImpl}），处理角色组/岗位组查询、手机/邮箱唯一性校验、个人资料更新、密码重置与头像地址更新；</li>
 *   <li>{@link TokenService}：登录令牌服务，负责将更新后的 {@link LoginUser} 刷新写回 Redis 会话缓存，保证无需重新登录即可生效；</li>
 *   <li>{@link FileUploadUtils}、{@link FileUtils}、{@link DoupiConfig}、{@link MimeTypeUtils}：处理头像图片的扩展名校验、本地存储路径解析及旧头像文件删除；</li>
 *   <li>{@link SecurityUtils}、{@link DateUtils}、{@link StringUtils}、{@link Log}：提供密码加密与比对、时间获取、空串判断及操作审计日志切面支持。</li>
 * </ul>
 * </p>
 * <p>业务定位与适用场景：服务于管理后台右上角「个人中心」页面及个人头像/密码修改弹窗，所有操作均严格限定在当前认证会话对应的用户自身范围（通过 {@code getLoginUser()} 推导身份，防止越权篡改他人资料）。</p>
 *
 * <p>【调用总览】</p>
 * <ul>
 *   <li>上游调用方：已登录用户的 Web 管理端或客户端，通过 {@code /system/user/profile} 下属路由发起请求（本类未被其他后端 Java 类直接引用）。</li>
 *   <li>下游依赖：
 *     <ul>
 *       <li>{@link ISysUserService}（{@code SysUserServiceImpl}） -&gt; {@code SysUserMapper}（操作 {@code sys_user}）、{@code SysRoleMapper}（查询 {@code sys_role} / {@code sys_user_role}）、{@code SysPostMapper}（查询 {@code sys_post} / {@code sys_user_post}）；</li>
 *       <li>{@link TokenService} -&gt; {@code RedisCache}（刷新 Redis 中存储的 {@link LoginUser} 缓存对象）；</li>
 *       <li>{@link FileUploadUtils} / {@link FileUtils} / {@link DoupiConfig} -&gt; 服务器本地磁盘目录（头像存储与旧文件清理）。</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * @author doupi
 */
@RestController
@RequestMapping("/system/user/profile")
public class SysProfileController extends BaseController
{
    /**
     * 用户管理业务服务接口，用于查询用户信息、所属角色/岗位组以及执行个人资料、密码和头像持久化更新
     */
    @Autowired
    private ISysUserService userService;

    /**
     * 登录令牌缓存服务，用于在个人信息、密码或头像变更后同步刷新 Redis 中的 {@link LoginUser} 会话数据
     */
    @Autowired
    private TokenService tokenService;

    /**
     * 获取当前登录用户的个人信息详情
     *
     * <p>核心业务逻辑：
     * 1. 通过 {@link BaseController#getLoginUser()} 从当前认证上下文获取登录用户缓存对象 {@link LoginUser} 及内嵌的 {@link SysUser} 实体；
     * 2. 将 {@code user} 放入 {@link AjaxResult} 的 {@code data} 字段；
     * 3. 分别查询当前用户名所属的角色名称拼接串（{@code roleGroup}）与岗位名称拼接串（{@code postGroup}）并附加到返回结果中。
     * </p>
     * <p>事务与校验标注：
     * <ul>
     *   <li>事务：不涉及（未标注 {@code @Transactional}，纯只读操作）；</li>
     *   <li>权限校验：未标注 {@code @PreAuthorize}，任何已通过认证的登录用户均可访问自身资料；</li>
     *   <li>参数校验：无入参。</li>
     * </ul>
     * </p>
     * <p>边界与异常说明：若当前请求未携带有效令牌，{@code getLoginUser()} 将无法获取有效会话（通常由 Spring Security 前置过滤器拦截）；若用户暂未绑定任何角色或岗位，{@code roleGroup} / {@code postGroup} 返回空字符串 {@code ""}。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：HTTP {@code GET /system/user/profile}（前端进入个人中心页面时加载基本信息、所属角色及所属岗位）。</li>
     *   <li>内部依赖：调用 {@link BaseController#getLoginUser()} 获取会话用户，调用 {@link AjaxResult#success(Object)} 构造返回结构。</li>
     *   <li>下游交互：{@code GET /system/user/profile} -&gt; {@code SysProfileController.profile} -&gt; {@code ISysUserService.selectUserRoleGroup / selectUserPostGroup} -&gt; {@code SysRoleMapper.selectRolesByUserName}（表 {@code sys_role}、{@code sys_user_role}、{@code sys_user}、{@code sys_dept}）与 {@code SysPostMapper.selectPostsByUserName}（表 {@code sys_post}、{@code sys_user_post}、{@code sys_user}）。</li>
     *   <li>返回流向：返回包含 {@code data}（{@link SysUser}）、{@code roleGroup}（String）、{@code postGroup}（String）的 {@link AjaxResult} 给前端个人中心展示。</li>
     * </ul>
     *
     * @return {@link AjaxResult} 统一响应对象，{@code data} 为当前 {@link SysUser}，扩展字段 {@code roleGroup} 为逗号分隔角色名，{@code postGroup} 为逗号分隔岗位名
     */
    @GetMapping
    public AjaxResult profile()
    {
        LoginUser loginUser = getLoginUser();
        SysUser user = loginUser.getUser();
        AjaxResult ajax = AjaxResult.success(user);
        ajax.put("roleGroup", userService.selectUserRoleGroup(loginUser.getUsername()));
        ajax.put("postGroup", userService.selectUserPostGroup(loginUser.getUsername()));
        return ajax;
    }

    /**
     * 修改当前登录用户的个人基本资料
     *
     * <p>核心业务逻辑：
     * 1. 通过 {@link BaseController#getLoginUser()} 获取当前会话对应的 {@code currentUser}，确保只修改当前登录用户自身记录；
     * 2. 仅将入参中的邮箱（{@code email}）、手机号（{@code phonenumber}）、性别（{@code sex}）覆盖到 {@code currentUser}（刻意保留不修改 {@code nickName} 的业务约束）；
     * 3. 若手机号非空，调用 {@code userService.checkPhoneUnique(currentUser)} 校验手机号是否被其他用户占用；
     * 4. 若邮箱非空，调用 {@code userService.checkEmailUnique(currentUser)} 校验邮箱是否被其他用户占用；
     * 5. 调用 {@code userService.updateUserProfile(currentUser)} 更新数据库用户信息；
     * 6. 若更新成功（影响行数 &gt; 0），调用 {@code tokenService.setLoginUser(loginUser)} 同步刷新 Redis 中的登录用户缓存并返回成功，否则返回异常提示。
     * </p>
     * <p>事务与校验标注：
     * <ul>
     *   <li>事务：不涉及（未标注 {@code @Transactional}，仅执行单表 UPDATE 后刷新 Redis 缓存）；</li>
     *   <li>权限校验：未标注 {@code @PreAuthorize}，通过服务端会话 {@code getLoginUser()} 锁定本人身份，防止越权修改他人资料；</li>
     *   <li>参数校验：未标注 {@code @Validated}，手工通过 {@code StringUtils.isNotEmpty} 与唯一性方法校验手机号和邮箱；</li>
     *   <li>操作日志：标注 {@code @Log(title = "个人信息", businessType = BusinessType.UPDATE)}，记录个人资料变更审计日志。</li>
     * </ul>
     * </p>
     * <p>边界与异常说明：
     * - 手机号或邮箱为空串/null 时跳过对应唯一性检查，允许置空更新；
     * - 若手机号或邮箱与系统内其他用户重复，直接返回 {@code AjaxResult.error(...)}；
     * - 并发情况下如多个请求同时修改为同一手机号，唯一性校验在应用层无锁执行，受库表约束或后写覆盖影响；
     * - 同步调用 {@code tokenService.setLoginUser} 时若用户并发登出导致 Redis 键不存在，底层使用 {@code setCacheObjectIfPresent} 安全跳过而不会报错。
     * </p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：HTTP {@code PUT /system/user/profile}（前端个人中心基本资料表单保存按钮）。</li>
     *   <li>内部依赖：调用 {@link BaseController#getLoginUser()}、{@link BaseController#error(String)}、{@link BaseController#success()}。</li>
     *   <li>下游交互：{@code PUT /system/user/profile} -&gt; {@code SysProfileController.updateProfile} -&gt; {@code ISysUserService.checkPhoneUnique / checkEmailUnique / updateUserProfile} -&gt; {@code SysUserMapper.checkPhoneUnique / checkEmailUnique / updateUser}（数据库表 {@code sys_user}），以及 {@code TokenService.setLoginUser} -&gt; {@code RedisCache}。</li>
     *   <li>返回流向：返回 {@link AjaxResult} 给前端提示资料保存成功或手机号/邮箱重复错误。</li>
     * </ul>
     *
     * @param user 前端提交的个人资料对象（JSON 请求体），仅读取其中的 {@code email}、{@code phonenumber}、{@code sex} 字段，忽略 {@code userId}、{@code nickName} 等敏感或受控字段
     * @return {@link AjaxResult} 操作结果对象（成功返回 {@code code=200}；唯一性冲突或更新失败返回具体错误提示）
     */
    @Log(title = "个人信息", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult updateProfile(@RequestBody SysUser user)
    {
        LoginUser loginUser = getLoginUser();
        // 基于服务端登录态中的 currentUser 赋值，避免前端传入 userId 或越权字段篡改其他账号数据
        SysUser currentUser = loginUser.getUser();
        // 昵称由系统管理员统一维护，个人中心不允许自行修改昵称（仅允许修改邮箱、手机、性别）
        // currentUser.setNickName(user.getNickName());
        currentUser.setEmail(user.getEmail());
        currentUser.setPhonenumber(user.getPhonenumber());
        currentUser.setSex(user.getSex());
        // 仅在手机号非空时判重，允许用户清空或保留空手机号
        if (StringUtils.isNotEmpty(user.getPhonenumber()) && !userService.checkPhoneUnique(currentUser))
        {
            return error("修改用户'" + loginUser.getUsername() + "'失败，手机号码已存在");
        }
        // 仅在邮箱非空时判重，确保邮箱唯一性且不阻碍未填写邮箱的场景
        if (StringUtils.isNotEmpty(user.getEmail()) && !userService.checkEmailUnique(currentUser))
        {
            return error("修改用户'" + loginUser.getUsername() + "'失败，邮箱账号已存在");
        }
        if (userService.updateUserProfile(currentUser) > 0)
        {
            // 更新缓存用户信息
            tokenService.setLoginUser(loginUser);
            return success();
        }
        return error("修改个人信息异常，请联系管理员");
    }

    /**
     * 修改当前登录用户的账号密码
     *
     * <p>核心业务逻辑：
     * 1. 从请求体 Map 中解析明文 {@code oldPassword} 与 {@code newPassword}；
     * 2. 根据当前会话用户 ID 从数据库重新查询最新用户记录 {@code userService.selectUserById(userId)} 获取持久化加密密码；
     * 3. 使用 {@link SecurityUtils#matchesPassword(String, String)} 校验旧密码是否正确，错误则返回失败提示；
     * 4. 校验新密码是否与当前加密密码相同，相同则返回「新密码不能与旧密码相同」；
     * 5. 使用 {@link SecurityUtils#encryptPassword(String)} 对新密码进行 BCrypt 加密，并调用 {@code userService.resetUserPwd(userId, newPassword)} 持久化；
     * 6. 更新内存与 Redis 会话缓存中的密码及密码最后修改时间 {@code pwdUpdateDate}，调用 {@code tokenService.setLoginUser(loginUser)} 刷回缓存。
     * </p>
     * <p>事务与校验标注：
     * <ul>
     *   <li>事务：不涉及（未标注 {@code @Transactional}，执行单条密码更新 SQL）；</li>
     *   <li>权限校验：未标注 {@code @PreAuthorize}，通过服务端 {@code getLoginUser()} 限定仅能修改本人密码；</li>
     *   <li>参数校验：未标注 {@code @Validated}，入参为通用 {@code Map<String, String>}；</li>
     *   <li>操作日志：标注 {@code @Log(title = "个人信息", businessType = BusinessType.UPDATE)}，由切面脱敏/记录操作日志。</li>
     * </ul>
     * </p>
     * <p>边界与异常说明：
     * - 从数据库重新读取密码而非直接信任缓存密码，确保密码核验依据最新持久化事实；
     * - 若 {@code oldPassword} 或 {@code newPassword} 为 {@code null}，传入 BCrypt {@code matchesPassword} 时可能由底层密码编码器返回 {@code false} 或抛出 {@code IllegalArgumentException}（需前端保证非空提交）；
     * - 数据库更新影响行数 &lt;= 0 时返回通用错误提示。
     * </p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：HTTP {@code PUT /system/user/profile/updatePwd}（前端个人中心「修改密码」表单提交）。</li>
     *   <li>内部依赖：调用 {@link BaseController#getLoginUser()}、{@link SecurityUtils#matchesPassword}、{@link SecurityUtils#encryptPassword}、{@link DateUtils#getNowDate()}。</li>
     *   <li>下游交互：{@code PUT /system/user/profile/updatePwd} -&gt; {@code SysProfileController.updatePwd} -&gt; {@code ISysUserService.selectUserById / resetUserPwd} -&gt; {@code SysUserMapper.selectUserById / resetUserPwd}（数据库表 {@code sys_user}），以及 {@code TokenService.setLoginUser} -&gt; {@code RedisCache}。</li>
     *   <li>返回流向：返回 {@link AjaxResult} 至前端页面，提示密码修改成功或旧密码错误/新旧密码重复等错误原因。</li>
     * </ul>
     *
     * @param params 密码参数映射（JSON 请求体），需包含 {@code oldPassword}（原明文密码）与 {@code newPassword}（新明文密码）两个键
     * @return {@link AjaxResult} 操作结果对象（修改成功返回 {@code code=200}；校验不通过或异常返回对应错误文案）
     */
    @Log(title = "个人信息", businessType = BusinessType.UPDATE)
    @PutMapping("/updatePwd")
    public AjaxResult updatePwd(@RequestBody Map<String, String> params)
    {
        String oldPassword = params.get("oldPassword");
        String newPassword = params.get("newPassword");
        LoginUser loginUser = getLoginUser();
        Long userId = loginUser.getUserId();
        // 从数据库重新查询密码，防止因多端修改密码导致缓存中的旧密码信息过期
        SysUser user = userService.selectUserById(userId);
        String password = user.getPassword();
        if (!SecurityUtils.matchesPassword(oldPassword, password))
        {
            return error("修改密码失败，旧密码错误");
        }
        if (SecurityUtils.matchesPassword(newPassword, password))
        {
            return error("新密码不能与旧密码相同");
        }
        newPassword = SecurityUtils.encryptPassword(newPassword);
        if (userService.resetUserPwd(userId, newPassword) > 0)
        {
            // 更新缓存用户密码&密码最后更新时间
            loginUser.getUser().setPwdUpdateDate(DateUtils.getNowDate());
            loginUser.getUser().setPassword(newPassword);
            tokenService.setLoginUser(loginUser);
            return success();
        }
        return error("修改密码异常，请联系管理员");
    }

    /**
     * 上传并更新当前登录用户头像
     *
     * <p>核心业务逻辑：
     * 1. 检查上传文件 {@code file} 是否非空；
     * 2. 获取当前登录用户 {@link LoginUser}，调用 {@link FileUploadUtils#upload(String, MultipartFile, String[], boolean)} 将图片保存至系统配置的头像目录（{@code DoupiConfig.getAvatarPath()}），限定图片扩展名白名单 {@link MimeTypeUtils#IMAGE_EXTENSION} 并采用 UUID 自定义文件名防止重名覆盖；
     * 3. 调用 {@code userService.updateUserAvatar(loginUser.getUserId(), avatar)} 将新头像相对访问路径更新至数据库；
     * 4. 若数据库更新成功且用户原有旧头像路径非空，调用 {@link FileUtils#deleteFile(String)} 删除磁盘上的旧头像文件释放空间；
     * 5. 更新 {@code loginUser} 缓存中的头像路径并刷新 Redis 会话，返回包含 {@code imgUrl} 的成功响应。
     * </p>
     * <p>事务与校验标注：
     * <ul>
     *   <li>事务：不涉及（未标注 {@code @Transactional}，先写磁盘再更新数据库并异步/同步清理旧文件）；</li>
     *   <li>权限校验：未标注 {@code @PreAuthorize}，基于当前登录会话修改本人头像；</li>
     *   <li>参数校验：通过 {@code @RequestParam("avatarfile")} 绑定上传文件，由 {@code FileUploadUtils.upload} 校验文件名长度、大小限制与图片类型白名单；</li>
     *   <li>操作日志：标注 {@code @Log(title = "用户头像", businessType = BusinessType.UPDATE)}，记录头像变更审计日志。</li>
     * </ul>
     * </p>
     * <p>边界与异常说明：
     * - 上传文件为空时跳过上传直接返回「上传图片异常，请联系管理员」；
     * - 方法声明 {@code throws Exception}，当文件超过大小上限（{@code FileSizeLimitExceededException}）、文件名过长（{@code FileNameLengthLimitExceededException}）、扩展名非法（{@code InvalidExtensionException}）或磁盘读写异常（{@code IOException}）时向上抛出，由全局异常处理器捕获响应；
     * - 仅在数据库头像字段更新成功后再删除旧头像，避免数据库更新失败导致原头像丢失。
     * </p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：HTTP {@code POST /system/user/profile/avatar}（前端个人中心头像裁剪弹窗上传请求，表单字段名 {@code avatarfile}）。</li>
     *   <li>内部依赖：调用 {@link BaseController#getLoginUser()}、{@link DoupiConfig#getAvatarPath()}、{@link DoupiConfig#getProfile()}、{@link FileUploadUtils#upload}、{@link FileUtils#stripPrefix}、{@link FileUtils#deleteFile}。</li>
     *   <li>下游交互：{@code POST /system/user/profile/avatar} -&gt; {@code SysProfileController.avatar} -&gt; 服务器本地磁盘（写入新头像并清理旧头像）、{@code ISysUserService.updateUserAvatar} -&gt; {@code SysUserMapper.updateUserAvatar}（数据库表 {@code sys_user}），以及 {@code TokenService.setLoginUser} -&gt; {@code RedisCache}。</li>
     *   <li>返回流向：返回 {@link AjaxResult}（附带 {@code imgUrl} 字段），供前端即时回显新头像并更新顶部导航栏用户头像。</li>
     * </ul>
     *
     * @param file 上传的头像图片文件（{@code multipart/form-data} 请求参数 {@code avatarfile}），须符合 {@link MimeTypeUtils#IMAGE_EXTENSION} 允许的图片格式与系统大小限制
     * @return {@link AjaxResult} 操作结果对象，成功时额外包含 {@code imgUrl}（新头像访问路径），文件为空或更新失败返回错误提示
     * @throws Exception 当文件大小超限、文件名超长、图片格式不支持或磁盘存储发生 I/O 异常时抛出
     */
    @Log(title = "用户头像", businessType = BusinessType.UPDATE)
    @PostMapping("/avatar")
    public AjaxResult avatar(@RequestParam("avatarfile") MultipartFile file) throws Exception
    {
        if (!file.isEmpty())
        {
            LoginUser loginUser = getLoginUser();
            // 第四个参数传 true 表示使用日期目录+UUID重命名，避免不同用户同文件名冲突或路径穿越风险
            String avatar = FileUploadUtils.upload(DoupiConfig.getAvatarPath(), file, MimeTypeUtils.IMAGE_EXTENSION, true);
            if (userService.updateUserAvatar(loginUser.getUserId(), avatar))
            {
                String oldAvatar = loginUser.getUser().getAvatar();
                // 仅在数据库更新成功且存在历史头像时清理旧文件，去除资源前缀后拼接物理根目录
                if (StringUtils.isNotEmpty(oldAvatar))
                {
                    FileUtils.deleteFile(DoupiConfig.getProfile() + FileUtils.stripPrefix(oldAvatar));
                }
                AjaxResult ajax = AjaxResult.success();
                ajax.put("imgUrl", avatar);
                // 更新缓存用户头像
                loginUser.getUser().setAvatar(avatar);
                tokenService.setLoginUser(loginUser);
                return ajax;
            }
        }
        return error("上传图片异常，请联系管理员");
    }
}
