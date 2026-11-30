-- MINI-03/04 additive migration. Requires MINI-02 first. MySQL 8.4.
-- Back up data/schema/triggers; rehearse in an isolated database. DDL auto-commits.
-- Existing content is NOT silently declared published; review and republish through CMS.
-- Existing appointments stay LEGACY with no inferred identity; no phone-based ownership migration.

ALTER TABLE `doupi_cms_article`
  ADD COLUMN `revision` INT NOT NULL DEFAULT 1 COMMENT '新增，修订',
  ADD COLUMN `version` BIGINT NOT NULL DEFAULT 0 COMMENT '新增，并发编辑发布',
  ADD COLUMN `published_at` DATETIME(3) NULL COMMENT '新增，真实发布时间',
  ADD COLUMN `published_by` BIGINT NULL COMMENT '新增，发布身份';

ALTER TABLE `doupi_cms_page`
  ADD COLUMN `revision` INT NOT NULL DEFAULT 1 COMMENT '新增，页面区块共同修订',
  ADD COLUMN `version` BIGINT NOT NULL DEFAULT 0 COMMENT '新增，页面编辑根版本',
  ADD COLUMN `published_revision` INT NULL COMMENT '新增，公开版本',
  ADD COLUMN `published_at` DATETIME(3) NULL COMMENT '新增',
  ADD COLUMN `published_by` BIGINT NULL COMMENT '新增';

ALTER TABLE `doupi_cms_section`
  ADD COLUMN `revision` INT NOT NULL DEFAULT 1 COMMENT '新增，页面修订',
  ADD COLUMN `version` BIGINT NOT NULL DEFAULT 0 COMMENT '新增，并发编辑';

ALTER TABLE `doupi_recruit_appointment`
  ADD COLUMN `visitor_identity_id` BIGINT NULL COMMENT '新增，关联已识别访客的sys_external_identity，不能自动继承员工权限',
  ADD COLUMN `public_access_token_hash` CHAR(64) NULL COMMENT '新增，Web查询高熵访问凭证的摘要，结合本人核验；不存明文凭证',
  ADD COLUMN `visit_on` DATE NULL COMMENT '新增，校验后日期',
  ADD COLUMN `assigned_teacher_user_id` BIGINT NULL COMMENT '新增，明确sys_user关联',
  ADD COLUMN `verifier_user_id` BIGINT NULL COMMENT '新增，核销身份',
  ADD COLUMN `source_channel` VARCHAR(16) NOT NULL DEFAULT 'LEGACY' COMMENT '新增，四端来源，仅审计',
  ADD COLUMN `create_key` VARCHAR(64) NULL COMMENT '新增，创建重试键',
  ADD COLUMN `create_actor_key` VARCHAR(128) NULL COMMENT '新增，认证家长或受控访客会话，不由任意body指定',
  ADD COLUMN `payload_hash` CHAR(64) NULL COMMENT '新增，规范创建摘要',
  ADD COLUMN `version` BIGINT NOT NULL DEFAULT 0 COMMENT '新增，分配/取消/核销并发';

ALTER TABLE doupi_recruit_appointment
 ADD UNIQUE KEY uk_appointment_create(create_actor_key,create_key),
 ADD UNIQUE KEY uk_appointment_public_token(public_access_token_hash),
 ADD INDEX idx_appointment_visitor(visitor_identity_id,appointment_id),
 ADD INDEX idx_appointment_teacher(assigned_teacher_user_id,status,visit_on),
 ADD INDEX idx_appointment_owner(openid,appointment_id),
 ADD INDEX idx_appointment_code(campus_id,check_in_code,status),
 ADD INDEX idx_appointment_capacity(campus_id,visit_date,time_slot,status,appointment_id);
ALTER TABLE doupi_cms_article ADD INDEX idx_article_public(status,kind,published_at,article_id);
ALTER TABLE doupi_cms_page ADD INDEX idx_page_public(status,page_slug);
ALTER TABLE doupi_cms_section ADD INDEX idx_section_revision(page_id,revision,sort_order);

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
  CONSTRAINT ck_recruit_action_actor CHECK (NOT actor_user_id IS NULL OR NOT actor_identity_id IS NULL),
  CONSTRAINT ck_recruit_action_code CHECK (action_code IN ('CREATE', 'CANCEL', 'CONFIRM', 'VERIFY', 'REMARK'))
)
ENGINE=InnoDB
DEFAULT CHARACTER SET=utf8mb4
COLLATE=utf8mb4_unicode_ci
COMMENT='预约状态和接待备注审计，与预约及通知同事务';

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
  CONSTRAINT ck_recruit_notice_read CHECK (is_read IN (0, 1)),
  CONSTRAINT ck_recruit_notice_provider CHECK (provider_status IN ('NOT_REQUESTED', 'PENDING', 'ACCEPTED', 'FAILED', 'UNKNOWN'))
)
ENGINE=InnoDB
DEFAULT CHARACTER SET=utf8mb4
COLLATE=utf8mb4_unicode_ci
COMMENT='招生访客站内通知；未接真实微信发送不记录已发送';

ALTER TABLE doupi_recruit_appointment
 ADD CONSTRAINT fk_mini04_visitor FOREIGN KEY(visitor_identity_id) REFERENCES sys_external_identity(identity_id),
 ADD CONSTRAINT fk_mini04_assigned FOREIGN KEY(assigned_teacher_user_id) REFERENCES sys_user(user_id),
 ADD CONSTRAINT fk_mini04_verifier FOREIGN KEY(verifier_user_id) REFERENCES sys_user(user_id);
ALTER TABLE recruit_appointment_action
 ADD CONSTRAINT fk_mini04_action_root FOREIGN KEY(appointment_id) REFERENCES doupi_recruit_appointment(appointment_id),
 ADD CONSTRAINT fk_mini04_action_identity FOREIGN KEY(actor_identity_id) REFERENCES sys_external_identity(identity_id),
 ADD CONSTRAINT fk_mini04_action_user FOREIGN KEY(actor_user_id) REFERENCES sys_user(user_id);
ALTER TABLE recruit_notification
 ADD CONSTRAINT fk_mini04_notice_root FOREIGN KEY(appointment_id) REFERENCES doupi_recruit_appointment(appointment_id),
 ADD CONSTRAINT fk_mini04_notice_identity FOREIGN KEY(recipient_identity_id) REFERENCES sys_external_identity(identity_id);

-- Scan-only booking confirmed 2026-11-13; never infer staff scope from a QR.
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

ALTER TABLE recruit_campus_scope
 ADD CONSTRAINT fk_mini04_scope_campus FOREIGN KEY(campus_id) REFERENCES doupi_recruit_campus(campus_id),
 ADD CONSTRAINT fk_mini04_scope_dept FOREIGN KEY(dept_id) REFERENCES sys_dept(dept_id);
ALTER TABLE recruit_invitation
 ADD CONSTRAINT fk_mini04_invite_staff FOREIGN KEY(staff_user_id) REFERENCES sys_user(user_id),
 ADD CONSTRAINT fk_mini04_invite_campus FOREIGN KEY(campus_id) REFERENCES doupi_recruit_campus(campus_id);
ALTER TABLE doupi_recruit_appointment
 ADD COLUMN invitation_id BIGINT NULL COMMENT '真实扫码邀请来源，历史为空',
 ADD COLUMN inviter_user_id BIGINT NULL COMMENT '邀请员工快照，不等于接待人',
 ADD INDEX idx_appointment_invitation(invitation_id),
 ADD CONSTRAINT fk_mini04_invitation FOREIGN KEY(invitation_id) REFERENCES recruit_invitation(invitation_id),
 ADD CONSTRAINT fk_mini04_inviter FOREIGN KEY(inviter_user_id) REFERENCES sys_user(user_id);

-- Only creates the permission definition. School admin assigns approved staff roles and campus scope.
INSERT INTO sys_menu(menu_name,parent_id,order_num,path,component,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,remark)
SELECT '生成招生邀请',parent_id,99,'',NULL,1,0,'F','0','0','recruit:appointment:invite','#','migration',UTC_TIMESTAMP(),'学校核实员工；需另配校区部门范围'
FROM sys_menu WHERE perms='recruit:appointment:list'
 AND NOT EXISTS (SELECT 1 FROM (SELECT perms FROM sys_menu) existing WHERE perms='recruit:appointment:invite')
ORDER BY menu_id LIMIT 1;
