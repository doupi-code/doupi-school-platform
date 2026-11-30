# MINI-04 家长预约、本人查询与取消

## 1. 模块功能边界

进度与完成记录：以[根开发计划的唯一状态主表](../../开发计划.md#mini-04)为准；本节复选框只记录模块内任务，不另建模块状态。全部验收通过后，须在主表填写完成日期（YYYY-MM-DD）和可核查的验收证据链接，再勾选模块。已有基础、文档整理或参考验证均不代表业务验收完成。

实施状态以根计划为准。2026-11-13 已在现有工程实现；以下第5节指向实际源码，历史 planref 示例不再作为本模块实现。公共认证及命令边界见[公共契约](../00-shared/公共契约.md)。

**P0，3个工作日。** 一名单人Java开发者结合AI承担后端、客户端、联调与自测，不假定独立前端或QA团队。工期包括正常联调与人工场景检查，不含等待微信平台审核。App交付保持P1。

预约为P0。家长用真实微信身份提交必要资料、查本人预约、待确认／已确认状态和有效到校凭证，并取消尚未核销的预约。Web复用同一服务、规则和表；无收费、录取、佣金或完整CRM。本人列表与详情按identity授权；Web查询额外要求原访客身份、预约号与高熵凭证共同匹配。

文件路径与任务：

- 预约事务：现有 recruit 工程中的 VisitorAppointmentService、VisitorAppointmentMapper；复用 MiniIdentityMapper 幂等命令和 MiniSessionService 真实身份。
- 招生邀请：RecruitInvitationService、RecruitInvitationMapper 和原 `pages/admin/teacher-qrcode/`，不再调用缺失的 teacher.getInvitePayload。
- 页面：`pages/appointment/`、`appointment-list/`、`appointment-detail/`，复用 `utils/http.js`、`booking.js`、`invitation.js`；我的预约可继续原请求。
- 旧公开创建、手机号查询、详情与取消返回 410；旧员工状态处理通过 RecruitLegacyWriteService 校验动作权限、校区/接待人范围、根锁及版本。旧通用创建和删除拒绝；MINI-05 补专用办理界面。

**2026-11-13 用户确认：仍须扫码才能预约。** 家长从小程序首页扫描招生老师的二维码后进入表单，服务端核对32位随机邀请值、校区、有效期、员工状态、邀请权限和当前校区范围。码只记录 invitation_id/inviter_user_id，不把邀请人自动变成接待人。旧无服务端事实的8位码须由学校重新生成。老师码有效30天，更新立即撤销旧码；已经成功的原请求可重放当前结果，不重新校验旧码期限。

依赖：MINI-01/02认证、MINI-03公开校区/规则；sys_external_identity、doupi_recruit_appointment目标增量字段；招生后台与MINI-05共用状态。

验收：创建只写一笔预约；PENDING不显示有效凭证；并发最后一名额只一笔成功；本人不能查他人；同键超时重发重放原ID；取消与核销竞争按版本/根锁只提交一个结果，取消后凭证失效。

## 2. 接口设计清单

统一前缀`/api/v1`。响应为`{code:int,msg:string,traceId:string,replayed:boolean,data:object}`；BIGINT标识十进制字符串，版本为非负整数。Authorization:string为服务端Bearer JWT；写操作Idempotency-Key:string(8..64)必填。访客操作者由认证identity派生，员工由服务端账号、岗位和范围派生，不接收body中的操作者或角色授权。

| 接口名称 | 请求方式 | 路径 | 请求参数(字段名/类型/必填/含义) | 返回参数(字段名/类型/含义) | 权限要求 |
|---|---|---|---|---|---|
| 提交访校预约 | POST | `/api/v1/public/appointments` | Authorization:string／是／原受控identity会话；Idempotency-Key:string(8..64)／是；parentName:string(1..64)／是／联系人；parentPhone:string(11..16)／是／加号可选、11..15位数字；studentName:string(1..64)／是；studentGrade:string(1..64)／是；campusId:string(1..32)／是／公开校区ID；visitDate:string YYYY-MM-DD／是／上海日历日期；timeSlot:string(1..64)／是／开放时段名；querySecret:base64url string(43..128)／是／至少32字节密码学随机凭证；remark:string(0..500)／否／咨询需求；inviteKey:string(32)／是／扫码所得有效邀请 | HTTP201；appointmentId:string（预约ID）；appointmentNo:string（预约编号）；status:string（PENDING待确认/APPROVED已确认/CANCELLED已取消/VERIFIED已到校）；studentName/studentGrade:string（学生姓名/意向年级）；campusId/campusName:string（校区ID/名称）；visitDate:string YYYY-MM-DD（访校日期）；timeSlot:string（访校时段）；parentPhoneMasked:string（脱敏联系电话）；assignedTeacherName:string或null（已分配接待人姓名）；verifiedAt:string ISO8601或null（真实到校时间）；version:int>=0（并发版本）；checkInCode:string或null（仅本人APPROVED时的有效到校凭证） | 已认证外部identity；本期仅真实微信identity；来源由服务端固定写WECHAT_MINI；Web受控访客会话留待WEB-02 |
| 本人预约列表 | GET | `/api/v1/visitor/appointments` | Authorization:string／是；无body | items:object[]（最近100笔本人预约，每项appointmentId:string预约ID、appointmentNo:string编号、status:string当前状态、campusName:string校区名、visitDate:string YYYY-MM-DD日期、timeSlot:string时段、version:int并发版本） | identity本人 |
| 本人预约详情 | GET | `/api/v1/visitor/appointments/{id}` | Authorization:string／是；id:long>0路径／是 | appointmentId:string（预约ID）；appointmentNo:string（预约编号）；status:string（PENDING待确认/APPROVED已确认/CANCELLED已取消/VERIFIED已到校）；studentName/studentGrade:string（学生姓名/意向年级）；campusId/campusName:string（校区ID/名称）；visitDate:string YYYY-MM-DD（访校日期）；timeSlot:string（访校时段）；parentPhoneMasked:string（脱敏联系电话）；assignedTeacherName:string或null（已分配接待人姓名）；verifiedAt:string ISO8601或null（真实到校时间）；version:int>=0（并发版本）；checkInCode:string或null（仅本人APPROVED时的有效到校凭证） | 原identity本人；员工若同时为该家长也仅查自己 |
| 凭证查询本人预约 | POST | `/api/v1/public/appointments/query` | Authorization:string／是；appointmentNo:string(1..32)／是；querySecret:base64url string(43..128)／是 | appointmentId:string（预约ID）；appointmentNo:string（预约编号）；status:string（PENDING待确认/APPROVED已确认/CANCELLED已取消/VERIFIED已到校）；studentName/studentGrade:string（学生姓名/意向年级）；campusId/campusName:string（校区ID/名称）；visitDate:string YYYY-MM-DD（访校日期）；timeSlot:string（访校时段）；parentPhoneMasked:string（脱敏联系电话）；assignedTeacherName:string或null（已分配接待人姓名）；verifiedAt:string ISO8601或null（真实到校时间）；version:int>=0（并发版本）；checkInCode:string或null（仅本人APPROVED时的有效到校凭证） | 原identity+预约号+秘密凭证共同核验；仅手机号无效 |
| 取消本人预约 | POST | `/api/v1/public/appointments/{id}/cancel` | Authorization:string／是／Bearer会话；Idempotency-Key:string(8..64)／是／本次命令键；id:long>0路径／是；appointmentNo、querySecret同查询／是；expectedVersion:int>=0／是；reason:string(1..500)／是 | HTTP200；appointmentId:string（预约ID）；appointmentNo:string（预约编号）；status:string（PENDING待确认/APPROVED已确认/CANCELLED已取消/VERIFIED已到校）；studentName/studentGrade:string（学生姓名/意向年级）；campusId/campusName:string（校区ID/名称）；visitDate:string YYYY-MM-DD（访校日期）；timeSlot:string（访校时段）；parentPhoneMasked:string（脱敏联系电话）；assignedTeacherName:string或null（已分配接待人姓名）；verifiedAt:string ISO8601或null（真实到校时间）；version:int>=0（并发版本）；checkInCode:string或null（仅本人APPROVED时的有效到校凭证）；最终status=CANCELLED、checkInCode=null | 原identity本人+证明；PENDING/APPROVED可取消 |



| 本人招生邀请 | GET | `/api/v1/staff/appointment-invitation` | 员工Bearer会话 | invitationId/campusId/inviteKey/status/expiresAt；无有效码返回空对象 | recruit:appointment:invite；只读本人 |
| 生成或更新招生邀请 | POST | `/api/v1/staff/appointment-invitation` | Idempotency-Key；campusId:string(1..32) | 同上；replayed真实反映原请求重放 | 真实员工、invite权限及校区数据范围；不自动授权角色 |

## 3. 数据流转细节

| 接口 | 请求／认证来源 → 数据库明确字段 → 返回 | 事务、缓存与一致性 |
|---|---|---| 
| 创建 | parent/student字段→appointment.parent_name/parent_phone/student_name/student_grade；campusId→campus_id/campus_name快照；visitDate→visit_date/visit_on；timeSlot→time_slot；querySecret SHA256→public_access_token_hash；认证→visitor_identity_id/openid/source_channel/create_actor_key；key/hash→create_key/payload_hash；remark→remark；服务端生成appointment_no/status/check_in_code/version/create_time→返回预约视图 | 固定APPOINTMENT_CREATE，IDENTITY作用域，channel_idempotency先占键；核对当前有效邀请后锁published校区行；用当前锁定读 SELECT appointment_id FOR UPDATE 统计同campus/visit_date/time_slot有效预约（包含历史记录，避免 RR 快照漏计），检查配额；预约、CREATE轨迹、站内通知、HTTP201归档同事务。任何失败全回滚，缓存不分配名额 |
| 本人列表 | actor.identityId→appointment.visitor_identity_id WHERE条件；读取appointment_id/no/status/campus_name/visit_date/time_slot/version→items，ID转字符串 | DB按归属过滤后ORDER/LIMIT；不按手机号或客户端openid查单，不返未脱敏联系信息 |
| 本人详情 | 路径id→appointment_id；actor.identityId=visitor_identity_id→view；仅APPROVED返回check_in_code | 查不到和非本人均404；无缓存，后台更正立即可见 |
| 证明查询 | appointmentNo→appointment_no；当前identity对visitor_identity_id；querySecret恒时比对public_access_token_hash→view | 只读；证明永不进URL、日志或响应；Redis限制查询错误尝试，未匹配返回相同404 |
| 取消 | 路径id进入规范payload.appointmentId；proof/identity同查询；expectedVersion对version；reason→audit_remark；status=CANCELLED/check_in_code=NULL/version+1/update_time；CANCEL轨迹previous_status/next_status/actor字段与通知→最终视图 | 固定APPOINTMENT_CANCEL，IDENTITY+key；先幂等再锁预约检查版本；已取消可返回当前最终态；VERIFIED拒绝。与核销共用根行锁，失败不留通知；取消不影响库存或办公事项 |

## 4. 数据库补充设计

以下完整单表DDL与[最新目标结构](../../database/target/schema.sql)一致；[线上基线](../../database/baseline/production-2026-11-05.sql)仅表示已存在结构。正式身份增量已执行；本模块新增字段、表和索引已在隔离 MySQL 演练，正式库待发布窗口执行。历史数据前提见[结构差异](../../docs/engineering/05-数据库结构差异.md)。完整空库脚本按先表后外键执行依赖排序，本文不作为正式库迁移脚本。

**doupi_recruit_appointment**

```sql
CREATE TABLE `doupi_recruit_appointment` (
  `appointment_id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '预约ID',
  `appointment_no` VARCHAR(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '预约单号',
  `openid` VARCHAR(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `status` VARCHAR(20) COLLATE utf8mb4_unicode_ci DEFAULT 'PENDING' COMMENT '状态: PENDING-待审核 APPROVED-已通过 CANCELLED-已取消 VERIFIED-已核销/已到校',
  `parent_name` VARCHAR(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '家长姓名',
  `parent_phone` VARCHAR(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `student_name` VARCHAR(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '学生姓名',
  `student_gender` VARCHAR(10) COLLATE utf8mb4_unicode_ci DEFAULT '男' COMMENT '学生性别',
  `student_grade` VARCHAR(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `current_school` VARCHAR(128) COLLATE utf8mb4_unicode_ci DEFAULT '' COMMENT '原就读学校',
  `campus_id` VARCHAR(32) COLLATE utf8mb4_unicode_ci DEFAULT 'default' COMMENT '校区ID',
  `campus_name` VARCHAR(64) COLLATE utf8mb4_unicode_ci DEFAULT '汉阳校区' COMMENT '校区名称',
  `visit_date` VARCHAR(20) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '预约访校日期(YYYY-MM-DD)',
  `time_slot` VARCHAR(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '预约时间段',
  `check_in_code` VARCHAR(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `teacher_id` VARCHAR(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `teacher_name` VARCHAR(64) COLLATE utf8mb4_unicode_ci DEFAULT '' COMMENT '对接教师姓名',
  `verify_time` DATETIME DEFAULT NULL COMMENT '核销到校时间',
  `verifier` VARCHAR(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `remark` VARCHAR(500) COLLATE utf8mb4_unicode_ci DEFAULT '' COMMENT '家长备注/诉求',
  `audit_remark` VARCHAR(500) COLLATE utf8mb4_unicode_ci DEFAULT '' COMMENT '审核/接待备注',
  `create_by` VARCHAR(64) COLLATE utf8mb4_unicode_ci DEFAULT '' COMMENT '创建者',
  `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP() COMMENT '创建时间',
  `update_by` VARCHAR(64) COLLATE utf8mb4_unicode_ci DEFAULT '' COMMENT '更新者',
  `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP() ON UPDATE CURRENT_TIMESTAMP() COMMENT '更新时间',
  invitation_id BIGINT NULL COMMENT '真实扫码邀请来源，历史为空',
  inviter_user_id BIGINT NULL COMMENT '邀请员工快照，不等于接待人',
  INDEX idx_appointment_invitation(invitation_id),
  INDEX idx_appointment_capacity(campus_id,visit_date,time_slot,status,appointment_id),
  PRIMARY KEY (`appointment_id`),
  UNIQUE `uk_appointment_no` (
    `appointment_no`
  ),
  INDEX `idx_phone` (`parent_phone`),
  INDEX `idx_visit_date` (`visit_date`),
  INDEX `idx_status` (`status`),
  `visitor_identity_id` BIGINT NULL COMMENT '新增，关联已识别访客的sys_external_identity，不能自动继承员工权限',
  `public_access_token_hash` CHAR(64) NULL COMMENT '新增，Web查询高熵访问凭证的摘要，结合本人核验；不存明文凭证',
  `visit_on` DATE NULL COMMENT '新增，校验后日期',
  `assigned_teacher_user_id` BIGINT NULL COMMENT '新增，明确sys_user关联',
  `verifier_user_id` BIGINT NULL COMMENT '新增，核销身份',
  `source_channel` VARCHAR(16) NOT NULL DEFAULT 'LEGACY' COMMENT '新增，四端来源，仅审计',
  `create_key` VARCHAR(64) NULL COMMENT '新增，创建重试键',
  `create_actor_key` VARCHAR(128) NULL COMMENT '新增，认证家长或受控访客会话，不由任意body指定',
  `payload_hash` CHAR(64) NULL COMMENT '新增，规范创建摘要',
  `version` BIGINT NOT NULL DEFAULT 0 COMMENT '新增，分配/取消/核销并发',
  UNIQUE `uk_appointment_create` (
    `create_actor_key`,
    `create_key`
  ),
  UNIQUE `uk_appointment_public_token` (
    `public_access_token_hash`
  ),
  INDEX `idx_appointment_visitor` (`visitor_identity_id`, `appointment_id`),
  INDEX `idx_appointment_teacher` (`assigned_teacher_user_id`, `status`, `visit_on`),
  INDEX `idx_appointment_owner` (`openid`, `appointment_id`),
  INDEX `idx_appointment_code` (`campus_id`, `check_in_code`, `status`)
)
ENGINE=InnoDB
DEFAULT CHARACTER SET=utf8mb4
COLLATE=utf8mb4_unicode_ci
COMMENT='访校预约表';
```

**doupi_recruit_campus**

```sql
CREATE TABLE `doupi_recruit_campus` (
  `campus_id` VARCHAR(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '校区ID',
  `campus_name` VARCHAR(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '校区名称',
  `title` VARCHAR(128) COLLATE utf8mb4_unicode_ci DEFAULT '华襄校园介绍' COMMENT '展示标题',
  `summary` TEXT COLLATE utf8mb4_unicode_ci COMMENT '简介概览',
  `intro` TEXT COLLATE utf8mb4_unicode_ci COMMENT '详细图文/介绍',
  `address` VARCHAR(255) COLLATE utf8mb4_unicode_ci DEFAULT '' COMMENT '校区地址',
  `latitude` DECIMAL(10, 6) DEFAULT '30.550000' COMMENT '纬度',
  `longitude` DECIMAL(10, 6) DEFAULT '114.280000' COMMENT '经度',
  `contact_phone` VARCHAR(32) COLLATE utf8mb4_unicode_ci DEFAULT '027-88888888' COMMENT '联系电话',
  `nature` VARCHAR(64) COLLATE utf8mb4_unicode_ci DEFAULT '全日制寄宿' COMMENT '办学性质',
  `section` VARCHAR(64) COLLATE utf8mb4_unicode_ci DEFAULT '小初高一贯制' COMMENT '开设学段',
  `cover_image` VARCHAR(512) COLLATE utf8mb4_unicode_ci DEFAULT '' COMMENT '封面图片URL',
  `published` TINYINT(1) DEFAULT '1' COMMENT '是否发布(1-是 0-否)',
  `sort_order` INT DEFAULT '0' COMMENT '排序',
  `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP() COMMENT '创建时间',
  `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP() ON UPDATE CURRENT_TIMESTAMP() COMMENT '更新时间',
  PRIMARY KEY (`campus_id`)
)
ENGINE=InnoDB
DEFAULT CHARACTER SET=utf8mb4
COLLATE=utf8mb4_unicode_ci
COMMENT='校区信息表';
```

**doupi_recruit_config**

```sql
CREATE TABLE `doupi_recruit_config` (
  `config_id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '配置ID',
  `config_key` VARCHAR(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '配置键',
  `config_value` TEXT COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '配置值(JSON或字符串)',
  `remark` VARCHAR(255) COLLATE utf8mb4_unicode_ci DEFAULT '' COMMENT '说明',
  `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP() ON UPDATE CURRENT_TIMESTAMP() COMMENT '更新时间',
  PRIMARY KEY (`config_id`),
  UNIQUE `uk_config_key` (
    `config_key`
  )
)
ENGINE=InnoDB
DEFAULT CHARACTER SET=utf8mb4
COLLATE=utf8mb4_unicode_ci
COMMENT='招生与系统配置表';
```

**sys_external_identity**

```sql
CREATE TABLE `sys_external_identity` (
  `identity_id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '外部渠道身份',
  `provider` VARCHAR(16) NOT NULL COMMENT '如WECHAT，受控渠道类型',
  `app_id` VARCHAR(64) NOT NULL COMMENT '渠道应用标识，避免跨小程序subject冲突',
  `subject_id` VARCHAR(128) NOT NULL COMMENT '经渠道服务端认证的主体，非任意客户端字符串',
  `user_id` BIGINT NULL COMMENT '已核实绑定的学校员工，访客保持NULL',
  `link_status` VARCHAR(16) NOT NULL COMMENT 'VISITOR/PENDING/VERIFIED/REVOKED',
  `verified_by` BIGINT NULL COMMENT '学校核实操作人',
  `verified_at` DATETIME(3) NULL COMMENT '核实时间',
  `created_at` DATETIME(3) NOT NULL COMMENT '建立时间',
  PRIMARY KEY (`identity_id`),
  UNIQUE `uk_external_subject` (
    `provider`,
    `app_id`,
    `subject_id`
  ),
  INDEX `idx_external_user` (`user_id`, `link_status`),
  CONSTRAINT `fk_ref_087` FOREIGN KEY (`verified_by`) REFERENCES `sys_user` (
    `user_id`
  ) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `fk_ref_099` FOREIGN KEY (`user_id`) REFERENCES `sys_user` (
    `user_id`
  ) ON DELETE RESTRICT ON UPDATE RESTRICT
)
ENGINE=InnoDB
DEFAULT CHARACTER SET=utf8mb4
COLLATE=utf8mb4_unicode_ci
COMMENT='sys_external_identity';
```

**sys_user**

```sql
CREATE TABLE `sys_user` (
  `user_id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '用户ID',
  `dept_id` BIGINT DEFAULT NULL COMMENT '部门ID',
  `user_name` VARCHAR(30) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '用户账号',
  `nick_name` VARCHAR(30) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '用户昵称',
  `user_type` VARCHAR(2) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT '00' COMMENT '用户类型（00系统用户）',
  `email` VARCHAR(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT '' COMMENT '用户邮箱',
  `phonenumber` VARCHAR(11) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT '' COMMENT '手机号码',
  `sex` CHAR(1) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT '0' COMMENT '用户性别（0男 1女 2未知）',
  `avatar` VARCHAR(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT '' COMMENT '头像地址',
  `password` VARCHAR(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT '' COMMENT '密码',
  `status` CHAR(1) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT '0' COMMENT '账号状态（0正常 1停用）',
  `del_flag` CHAR(1) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT '0' COMMENT '删除标志（0代表存在 2代表删除）',
  `login_ip` VARCHAR(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT '' COMMENT '最后登录IP',
  `login_date` DATETIME DEFAULT NULL COMMENT '最后登录时间',
  `pwd_update_date` DATETIME DEFAULT NULL COMMENT '密码最后更新时间',
  `create_by` VARCHAR(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT '' COMMENT '创建者',
  `create_time` DATETIME DEFAULT NULL COMMENT '创建时间',
  `update_by` VARCHAR(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT '' COMMENT '更新者',
  `update_time` DATETIME DEFAULT NULL COMMENT '更新时间',
  `remark` VARCHAR(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '备注',
  `grade` VARCHAR(30) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT '' COMMENT '任教年级',
  `subject` VARCHAR(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT '' COMMENT '任教科目',
  `class_ids` VARCHAR(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT '' COMMENT '任教班级ID集合，逗号分隔',
  PRIMARY KEY (`user_id`),
  `auth_version` BIGINT NOT NULL DEFAULT 0 COMMENT '新增，停用/角色变更使旧会话失效',
  UNIQUE `uk_user_name` (
    `user_name`
  ),
  INDEX `idx_user_dept_status` (`dept_id`, `status`, `del_flag`),
  CONSTRAINT `fk_ref_000` FOREIGN KEY (`dept_id`) REFERENCES `sys_dept` (
    `dept_id`
  ) ON DELETE RESTRICT ON UPDATE RESTRICT
)
ENGINE=InnoDB
DEFAULT CHARACTER SET=utf8mb4
COLLATE=utf8mb4_unicode_ci
COMMENT='用户信息表';
```

**channel_idempotency**

```sql
/* Target schema definition. The complete schema is at database/target/schema.sql. */
/* This file adds six channel tables. Existing technical-design tables are not recreated. */
CREATE TABLE channel_idempotency (
  command_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '渠道命令主键',
  scope_key VARCHAR(128) NOT NULL COMMENT '服务端主体范围IDENTITY或STAFF，不接受body操作者',
  action_code VARCHAR(64) NOT NULL COMMENT '固定动作代码，目标ID只进入payload摘要',
  idempotency_key VARCHAR(64) NOT NULL COMMENT '客户端同一命令重试键',
  payload_hash CHAR(64) NOT NULL COMMENT '规范载荷SHA256，包含路径目标ID',
  http_status SMALLINT NULL COMMENT '成功归档HTTP状态，事务提交前填充',
  result_json JSON NULL COMMENT '可重放业务结果，不含token和查询明文凭证',
  created_at DATETIME(3) NOT NULL COMMENT 'UTC占键时间',
  PRIMARY KEY (command_id),
  UNIQUE uk_channel_command (
    scope_key,
    action_code,
    idempotency_key
  ) COMMENT '同主体同动作同键只执行一次',
  INDEX idx_channel_created (created_at, command_id)   COMMENT '审计查询和归档，不自动删除有效业务重试记录',
  CONSTRAINT ck_channel_result CHECK ((
    http_status IS NULL AND result_json IS NULL
  )
  OR (
    http_status BETWEEN 200 AND 299 AND NOT result_json IS NULL
  ))
)
ENGINE=InnoDB
DEFAULT CHARACTER SET=utf8mb4
COLLATE=utf8mb4_unicode_ci
COMMENT='无office_request根的渠道动作幂等，与业务同事务';
```

**recruit_appointment_action**

```sql
CREATE TABLE recruit_appointment_action (
  action_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '招生预约动作轨迹ID',
  appointment_id BIGINT NOT NULL COMMENT '同一预约聚合',
  actor_user_id BIGINT NULL COMMENT '真实员工操作者；访客为空',
  actor_identity_id BIGINT NULL COMMENT '真实认证渠道身份；纯员工密码登录可空',
  action_code VARCHAR(32) NOT NULL COMMENT 'CREATE、CANCEL、CONFIRM、VERIFY、REMARK固定动作',
  previous_status VARCHAR(20) NULL COMMENT '动作前状态，创建为空',
  next_status VARCHAR(20) NOT NULL COMMENT '动作后状态',
  remark VARCHAR(500) NOT NULL COMMENT '动作原因或学校处理说明',
  created_at DATETIME(3) NOT NULL COMMENT 'UTC事实时间',
  PRIMARY KEY (action_id),
  INDEX idx_recruit_action_root (appointment_id, action_id)   COMMENT '预约有序轨迹',
  INDEX idx_recruit_action_user (actor_user_id, created_at)   COMMENT '员工审计',
  INDEX idx_recruit_action_identity (actor_identity_id, created_at)   COMMENT '访客审计',
  CONSTRAINT fk_recruit_action_root FOREIGN KEY (appointment_id) REFERENCES doupi_recruit_appointment (
    appointment_id
  ) ON DELETE RESTRICT,
  CONSTRAINT fk_recruit_action_user FOREIGN KEY (actor_user_id) REFERENCES sys_user (
    user_id
  ) ON DELETE RESTRICT,
  CONSTRAINT fk_recruit_action_identity FOREIGN KEY (actor_identity_id) REFERENCES sys_external_identity (
    identity_id
  ) ON DELETE RESTRICT,
  CONSTRAINT ck_recruit_action_actor CHECK (NOT actor_user_id IS NULL OR NOT actor_identity_id IS NULL),
  CONSTRAINT ck_recruit_action_code CHECK (action_code IN ('CREATE', 'CANCEL', 'CONFIRM', 'VERIFY', 'REMARK'))
)
ENGINE=InnoDB
DEFAULT CHARACTER SET=utf8mb4
COLLATE=utf8mb4_unicode_ci
COMMENT='预约状态和接待备注审计，与预约及通知同事务';
```

**recruit_notification**

```sql
CREATE TABLE recruit_notification (
  notification_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '访客站内通知ID',
  appointment_id BIGINT NOT NULL COMMENT '业务预约引用',
  recipient_identity_id BIGINT NOT NULL COMMENT '定向访客身份',
  title VARCHAR(128) NOT NULL COMMENT '不含隐私的提示标题',
  content VARCHAR(500) NOT NULL COMMENT '最小站内提示，不含核销码和手机号',
  is_read TINYINT NOT NULL DEFAULT 0 COMMENT '仅站内阅读状态，非外部送达',
  read_at DATETIME(3) NULL COMMENT 'UTC首次阅读时间',
  provider_status VARCHAR(24) NOT NULL DEFAULT 'NOT_REQUESTED' COMMENT '外部消息状态，本示例未请求供应商发送',
  created_at DATETIME(3) NOT NULL COMMENT 'UTC生成时间',
  PRIMARY KEY (notification_id),
  INDEX idx_recruit_notice_recipient (recipient_identity_id, notification_id)   COMMENT '本人通知倒序查询',
  INDEX idx_recruit_notice_appointment (appointment_id, notification_id)   COMMENT '预约通知审计',
  CONSTRAINT fk_recruit_notice_appointment FOREIGN KEY (appointment_id) REFERENCES doupi_recruit_appointment (
    appointment_id
  ) ON DELETE RESTRICT,
  CONSTRAINT fk_recruit_notice_identity FOREIGN KEY (recipient_identity_id) REFERENCES sys_external_identity (
    identity_id
  ) ON DELETE RESTRICT,
  CONSTRAINT ck_recruit_notice_read CHECK (is_read IN (0, 1)),
  CONSTRAINT ck_recruit_notice_provider CHECK (provider_status IN ('NOT_REQUESTED', 'PENDING', 'ACCEPTED', 'FAILED', 'UNKNOWN'))
)
ENGINE=InnoDB
DEFAULT CHARACTER SET=utf8mb4
COLLATE=utf8mb4_unicode_ci
COMMENT='招生访客站内通知；未接真实微信发送不记录已发送';
```

**recruit_invitation**

```sql
CREATE TABLE recruit_invitation (
  invitation_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '招生邀请记录',
  staff_user_id BIGINT NOT NULL COMMENT '学校核实且有邀请权限的员工',
  campus_id VARCHAR(32) NOT NULL COMMENT '仅适用于此校区',
  invite_key CHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '随机邀请值，不授予员工或接待权限',
  status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/REVOKED，过期另按时间判断',
  expires_at DATETIME(3) NOT NULL COMMENT 'UTC失效时间',
  created_at DATETIME(3) NOT NULL COMMENT 'UTC创建时间',
  PRIMARY KEY (invitation_id),
  UNIQUE KEY uk_recruit_invite_key (invite_key),
  INDEX idx_recruit_invite_staff (staff_user_id,status,invitation_id),
  CONSTRAINT ck_recruit_invite_status CHECK (status IN ('ACTIVE','REVOKED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='扫码预约来源；员工权限及范围独立校验';
```

**recruit_campus_scope**

```sql
CREATE TABLE recruit_campus_scope (
  campus_id VARCHAR(32) NOT NULL COMMENT '既有校区字符串ID，不等于dept_id',
  dept_id BIGINT NOT NULL COMMENT '可办理该校区的学校部门；还须动作权限及数据范围',
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT 'UTC授权配置时间',
  PRIMARY KEY (campus_id, dept_id),
  INDEX idx_recruit_scope_dept (dept_id, campus_id)   COMMENT '按有效员工部门范围查询校区预约'
)
ENGINE=InnoDB
DEFAULT CHARACTER SET=utf8mb4
COLLATE=utf8mb4_unicode_ci
COMMENT='招生校区与学校部门授权映射，不将校区ID强转数字';
```

## 5. 代码实现骨架

- Controller：[MiniPublicController](../../doupi-server/doupi-recruit/src/main/java/com/doupi/recruit/controller/MiniPublicController.java) 解析请求/原命令键、真实会话限流、统一错误和 no-store 响应。
- Service：[VisitorAppointmentService](../../doupi-server/doupi-recruit/src/main/java/com/doupi/recruit/service/VisitorAppointmentService.java) 用 MySQL 事务封装命令、预约、轨迹和站内通知；[RecruitInvitationService](../../doupi-server/doupi-recruit/src/main/java/com/doupi/recruit/service/RecruitInvitationService.java) 校验学校员工和当前校区范围。
- Mapper：[VisitorAppointmentMapper.xml](../../doupi-server/doupi-recruit/src/main/resources/mapper/recruit/VisitorAppointmentMapper.xml)、[RecruitInvitationMapper.xml](../../doupi-server/doupi-recruit/src/main/resources/mapper/recruit/RecruitInvitationMapper.xml)，固定参数绑定；没有动态SQL字符串入口。
- 旧员工兼容：[RecruitLegacyWriteService](../../doupi-server/doupi-recruit/src/main/java/com/doupi/recruit/service/RecruitLegacyWriteService.java)。确认/取消/当日核销/备注受状态和范围校验；禁止任意改身份、校区、日期、凭证和归属。列表在SQL中按范围过滤后分页，统计同范围。

```java
@Transactional Result create(Map<String,Object> body, String key);
Map<String,Object> mine(); // WHERE visitor_identity_id=currentIdentity
Map<String,Object> detail(long id);
@Transactional Result cancel(long id, Map<String,Object> body, String key);
// create: 命令键锁 -> 有效邀请共享锁 -> 公开校区行锁 -> 当前锁定读容量 -> 预约/轨迹/通知/命令结果
// cancel: 命令键锁 -> 本人预约根锁 -> 证明/状态/版本 -> 取消/撤销凭证/轨迹/通知
```

命令结果只保存稳定的 appointmentId，重放再读当前状态；取消后重放创建请求不会恢复旧有效码。客户端保存原键原正文和32字节随机查询证明，收到结果后先保存本人凭证再清理待确认命令；账号切换不能读取或提交前账号的待确认命令。邀请同键重试只返回原邀请，即使后来已被更新撤销，也不会重新激活。

## 6. 边界与异常场景处理

- 日期解析非法、过去或超openDaysAhead、未开放slot、未发布campus：422/404；规则缺失或损坏503，不假设开放名额。
- 表单手机号仅用于本预约联系，不成为员工身份；资料最小化，不要求身份证或历史成绩。
- 同键同payload重放原响应，key变正文／目标409。提交中断保存key/body/querySecret；不能自动生成第二笔预约。确认未执行的422/404/409后可按正式错误修正表单，401/403保持原命令待身份恢复核对，重建命令前核对原结果。
- identity不匹配、错误预约号或错误proof统一404；限流429，Redis不可用503。凭证或会话遗失走学校人工核实，未接短信不能伪造短信验证码查单。
- 已取消无有效码；已核销不可取消；取消对核销并发冲突409后刷新。`BookingPolicyTest`验证状态边界，`ExternalCommandsTest`验证跨目标同键冲突及重放不执行业务。

### 实际验证与需要你手动完成

本地验证、隔离MySQL、正式库迁移、配置、线上联调、真机验收分开记录，见[实施记录](../../docs/engineering/2026-11-12-公开信息与预约实施记录.md)。本模块不因代码或本地测试通过而勾选完成。

- 必做：学校开发/运维按实施记录顺序备份并执行增量SQL、注入身份配置、配置员工邀请权限与校区范围、审核公开内容、发布配套后端和小程序，在两台真机验证。
- 按需：处理历史公共图片及旧码更换；迁移失败时按记录恢复同次备份并核对部分DDL，不盲目重跑。
- 已核实：MINI-02正式增量已执行；MINI-03/04仅隔离演练，正式库待手工执行；本次无后端部署或重启。
