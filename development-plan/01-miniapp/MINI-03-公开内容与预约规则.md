# MINI-03 共用正式内容、校区和预约规则

## 1. 模块功能边界

进度与完成记录：以[根开发计划的唯一状态主表](../../开发计划.md#mini-03)为准；本节复选框只记录模块内任务，不另建模块状态。全部验收通过后，须在主表填写完成日期（YYYY-MM-DD）和可核查的验收证据链接，再勾选模块。已有基础、文档整理或参考验证均不代表业务验收完成。

实施状态以根计划为准。2026-11-13 已在现有工程实现；以下第5节指向实际源码，历史 planref 示例不再作为本模块实现。公共认证及命令边界见[公共契约](../00-shared/公共契约.md)。

**优先级与工期：P0，2个工作日。** 以一名单人Java开发者结合AI完成后端、原生小程序或React页面、联调及自测估算，不假设另有前端或QA人员；工期含约半天人工场景核对，外部微信审核等待不算有效开发日。App完整交付仍为P1。

小程序首页、正式资讯、校区说明与Web门户共用CMS公开接口，预约日历只显示服务端正式规则。仅公开发布态资料，不返回内部通知、员工联系方式、私有文件路径、草稿内容；不另建小程序内容事实表。

文件路径与实施任务：

- 公开 CMS：`doupi-server/doupi-cms` 的 PublicCmsV1Controller、PublicCmsService、PublicCmsMapper。
- 校区与规则：`doupi-server/doupi-recruit` 的 MiniPublicController、MiniPublicService、AppointmentRules；旧 dispatcher 的公共读取复用相同投影。
- 页面：`doupi-miniApp/pages/index/`、`article-detail/`、`campus-detail/` 与预约表单；公开图片仅使用学校审核的 `/public-assets/`。

依赖：MINI-02 认证接口可供开发；发布前须完成真实身份验收，沿用MINI-01 HTTP；现有CMS正式发布的只读投影与公共素材能力；既有doupi_recruit_campus/config。公共图片必须已审核发布，不使用私有office/files地址。

验收：未发布/未来发布文章404；未发布校区不可预约；草稿页revision不一致不可见；规则缺失或非法503，不能默认为开放；Web和小程序读到同一timeSlots/openDaysAhead/needAudit。

## 2. 接口设计清单

接口前缀均为`/api/v1`。JSON统一`{code:int,msg:string,traceId:string,replayed:boolean,data:object}`；BIGINT标识使用十进制字符串，版本为非负整数。写操作的`Idempotency-Key:string(8..64)`必填，只重试原键及原正文。Authorization为`Bearer <服务端JWT>`；客户端角色、openid、userId、手机号不作为授权来源。除明确匿名接口外需要有效会话，返回401/403不降级为匿名员工。

| 接口名称 | 请求方式 | 路径 | 请求参数(字段名/类型/必填/含义) | 返回参数(字段名/类型/含义) | 权限要求 |
|---|---|---|---|---|---|
| 站点公开配置 | GET | `/api/v1/public/site` | 无 | config:object（公开键值集合）；config.site_name/site_name_en:string或缺省（学校中英文名称）；config.slogan/subtitle:string或缺省（标语/副标题）；config.address/hotlines/office_hours:string或缺省（地址/热线配置字符串/咨询时间）；config.icp:string或缺省（备案）；config.privacy_policy/privacy_version:string或缺省（正式隐私说明/版本） | 匿名 |
| 正式资讯列表 | GET | `/api/v1/public/articles` | query.kind:string／否默认updates，updates或notices；afterId:long>=0／否默认0／游标；limit:int1..50／否默认20 | items:object[]（正式文章列表，每项：articleId:string（文章ID）；title:string（正式标题）；kind:string（资讯类型）；category:string（栏目）；summary:string或null（摘要）；coverUrl:string或null（公共封面）；publishedAt:string ISO8601（真实发布时间）；revision:int（正式修订号））；nextAfterId:string或null（下一页游标，无下一页时为空） | 匿名 |
| 正式资讯详情 | GET | `/api/v1/public/articles/{id}` | id:long>0路径／是 | articleId:string（文章ID）；title:string（正式标题）；kind:string（资讯类型）；category:string（栏目）；summary:string或null（摘要）；coverUrl:string或null（公共封面）；publishedAt:string ISO8601（真实发布时间）；revision:int（正式修订号）；content:string或null（正式安全正文） | 匿名，只读已发布 |
| 正式页面与区块 | GET | `/api/v1/public/pages/{slug}` | slug:string(1..100)路径／是／小写字母数字和短横线 | slug:string（公开路由）；name:string（页面名称）；seoTitle/seoDescription:string或null（搜索展示标题/摘要）；revision:int（已发布修订）；publishedAt:string ISO8601（发布时间）；sections:object[]（同修订可见区块，每项sectionId:string区块ID、type:string允许的区块类型、name:string区块名称、content:object区块结构化内容） | 匿名，只读同发布修订 |
| 公开校区列表 | GET | `/api/v1/public/campuses` | 无 | items:object[]（已发布校区，每项：campus_id:string（校区ID）；campus_name:string（校区名称）；title:string或null（展示标题）；summary:string或null（简介）；address:string或null（公开地址）；contact_phone:string或null（公开联系电话）；cover_image:string或null（公共封面）；update_time:string ISO8601或null（更新时间）） | 匿名，仅published=1 |
| 公开校区详情 | GET | `/api/v1/public/campuses/{id}` | id:string(1..32)路径／是／校区ID | campus_id:string（校区ID）；campus_name:string（校区名称）；title:string或null（展示标题）；summary:string或null（简介）；address:string或null（公开地址）；contact_phone:string或null（公开联系电话）；cover_image:string或null（公共封面）；update_time:string ISO8601或null（更新时间）；intro:string或null（详细介绍）；latitude/longitude:decimal或null（公开纬度/经度） | 匿名，仅published=1 |
| 访校预约规则 | GET | `/api/v1/public/appointment-rules` | 无 | openDaysAhead:int1..60（可预约未来天数）；needAudit:boolean（是否需学校确认）；timeSlots:object[]（开放时段，每项name:string时段名称、maxQuota:positive-int名额上限） | 匿名，不返回内部配置 |



## 3. 数据流转细节

| 接口 | 请求／服务端来源 → 明确数据库字段 → 返回 | 事务、并发与缓存 |
|---|---|---|
| `/public/site` | doupi_cms_config.config_key白名单→config_value；不返回其他secret类配置→config对象 | 只读直接查库，无Redis业务缓存；配置表无发布态，只有学校确认的正式公共配置才能写入该白名单 |
| `/public/articles` | kind/afterId/limit→article.kind/article_id；status=0且published_at<=UTC now→限定投影→items/nextAfterId | 只读参数绑定，最多50；按主键稳定游标，无草稿缓存 |
| `/public/articles/{id}` | id→article_id且status=0/published_at有效→content等正式字段 | 查无与未发布均404；客户端以文本或经审核安全渲染器显示，不直接注入未经净化HTML |
| `/public/pages/{slug}` | slug→page.page_slug/status/published_at；published_revision=revision→section.page_id/revision/is_visible/sort_order→sections | 只读事务保持页与区块一致；编辑后根修订不同则不公开该草稿；不声称支持任意历史回滚 |
| `/public/campuses` | campus.published=1→campus_id/name/address/contact_phone/cover_image/update_time | 仅公开校区投影；不混入teacher_binding或学生表 |
| `/public/campuses/{id}` | id→campus_id且published=1→intro/坐标及公开联系方式 | 未发布404，地址坐标不提供授权能力 |
| `/public/appointment-rules` | config_key=basic_config→config_value.openDaysAhead/needAudit；time_slots→name/maxQuota→规则返回 | 每次创建重新读规则，展示不是抢占名额；重复时段、无slot、非正quota、超60天均503。无有效规则不补示例配置 |

## 4. 数据库补充设计

以下完整单表DDL与[最新目标结构](../../database/target/schema.sql)一致；[线上基线](../../database/baseline/production-2026-11-05.sql)仅表示已存在结构。正式身份增量已执行；本模块新增字段、表和索引已在隔离 MySQL 演练，正式库待发布窗口执行。历史数据前提见[结构差异](../../docs/engineering/05-数据库结构差异.md)。完整空库脚本按先表后外键执行依赖排序，本文不作为正式库迁移脚本。

**doupi_cms_config**

```sql
CREATE TABLE `doupi_cms_config` (
  `config_id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '参数ID',
  `config_key` VARCHAR(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '参数键名',
  `config_value` TEXT COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '参数键值(JSON或字符串)',
  `config_name` VARCHAR(128) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '参数中文名称',
  `remark` VARCHAR(255) COLLATE utf8mb4_unicode_ci DEFAULT '' COMMENT '备注说明',
  `create_by` VARCHAR(64) COLLATE utf8mb4_unicode_ci DEFAULT 'admin' COMMENT '创建者',
  `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP() COMMENT '创建时间',
  `update_by` VARCHAR(64) COLLATE utf8mb4_unicode_ci DEFAULT '' COMMENT '更新者',
  `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP() ON UPDATE CURRENT_TIMESTAMP() COMMENT '更新时间',
  PRIMARY KEY (`config_id`),
  UNIQUE `uk_config_key` (
    `config_key`
  )
)
ENGINE=InnoDB
DEFAULT CHARACTER SET=utf8mb4
COLLATE=utf8mb4_unicode_ci
COMMENT='官网门户参数表';
```

**doupi_cms_article**

```sql
CREATE TABLE `doupi_cms_article` (
  `article_id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '资讯ID',
  `title` VARCHAR(255) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '文章标题',
  `kind` VARCHAR(32) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'updates' COMMENT '类型: updates-高招资讯 notices-校园公告',
  `category` VARCHAR(64) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT '校园动态' COMMENT '栏目分类',
  `summary` VARCHAR(500) COLLATE utf8mb4_unicode_ci DEFAULT '' COMMENT '摘要提炼',
  `content` LONGTEXT COLLATE utf8mb4_unicode_ci COMMENT '富文本正文',
  `cover_url` VARCHAR(512) COLLATE utf8mb4_unicode_ci DEFAULT '' COMMENT '封面图片URL',
  `published_date` VARCHAR(20) COLLATE utf8mb4_unicode_ci DEFAULT '' COMMENT '发布日期(YYYY-MM-DD)',
  `author` VARCHAR(64) COLLATE utf8mb4_unicode_ci DEFAULT '汉外华襄校办' COMMENT '发布作者/署名',
  `status` CHAR(1) COLLATE utf8mb4_unicode_ci DEFAULT '0' COMMENT '状态: 0-正常发布 1-草稿箱',
  `sort_order` INT DEFAULT '0' COMMENT '排序权重',
  `create_by` VARCHAR(64) COLLATE utf8mb4_unicode_ci DEFAULT 'admin' COMMENT '创建者',
  `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP() COMMENT '创建时间',
  `update_by` VARCHAR(64) COLLATE utf8mb4_unicode_ci DEFAULT '' COMMENT '更新者',
  `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP() ON UPDATE CURRENT_TIMESTAMP() COMMENT '更新时间',
  PRIMARY KEY (`article_id`),
  INDEX `idx_kind` (`kind`),
  INDEX `idx_status` (`status`),
  `revision` INT NOT NULL DEFAULT 1 COMMENT '新增，修订',
  `version` BIGINT NOT NULL DEFAULT 0 COMMENT '新增，并发编辑发布',
  `published_at` DATETIME(3) NULL COMMENT '新增，真实发布时间',
  `published_by` BIGINT NULL COMMENT '新增，发布身份',
  INDEX `idx_article_public` (`kind`, `status`, `published_at`, `article_id`),
  CONSTRAINT `fk_ref_085` FOREIGN KEY (`published_by`) REFERENCES `sys_user` (
    `user_id`
  ) ON DELETE RESTRICT ON UPDATE RESTRICT
)
ENGINE=InnoDB
DEFAULT CHARACTER SET=utf8mb4
COLLATE=utf8mb4_unicode_ci
COMMENT='官网公文与资讯表';
```

**doupi_cms_page**

```sql
CREATE TABLE `doupi_cms_page` (
  `page_id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '页面ID',
  `page_slug` VARCHAR(100) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '页面访问路由 (如 / 或 about/campuses)',
  `page_name` VARCHAR(100) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '页面中文名称',
  `seo_title` VARCHAR(200) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'SEO标题',
  `seo_keywords` VARCHAR(200) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'SEO关键字',
  `seo_description` VARCHAR(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'SEO描述',
  `status` CHAR(1) COLLATE utf8mb4_unicode_ci DEFAULT '0' COMMENT '发布状态: 0=已发布, 1=草稿',
  `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP() COMMENT '创建时间',
  `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP() ON UPDATE CURRENT_TIMESTAMP() COMMENT '更新时间',
  PRIMARY KEY (`page_id`),
  UNIQUE `uk_slug` (
    `page_slug`
  ),
  `revision` INT NOT NULL DEFAULT 1 COMMENT '新增，页面区块共同修订',
  `version` BIGINT NOT NULL DEFAULT 0 COMMENT '新增，页面编辑根版本',
  `published_revision` INT NULL COMMENT '新增，公开版本',
  `published_at` DATETIME(3) NULL COMMENT '新增',
  `published_by` BIGINT NULL COMMENT '新增',
  INDEX `idx_page_public` (`status`, `page_slug`),
  CONSTRAINT `fk_ref_086` FOREIGN KEY (`published_by`) REFERENCES `sys_user` (
    `user_id`
  ) ON DELETE RESTRICT ON UPDATE RESTRICT
)
ENGINE=InnoDB
DEFAULT CHARACTER SET=utf8mb4
COLLATE=utf8mb4_unicode_ci
COMMENT='官网页面定义表';
```

**doupi_cms_section**

```sql
CREATE TABLE `doupi_cms_section` (
  `section_id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '区块ID',
  `page_id` BIGINT NOT NULL COMMENT '所属页面ID',
  `section_type` VARCHAR(50) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '区块类型: hero, results, intro, reasons, stories, faculty, campus, news, rich_text, faq',
  `section_name` VARCHAR(100) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '区块别名',
  `sort_order` INT DEFAULT '0' COMMENT '排序权重(越小越靠前)',
  `is_visible` TINYINT(1) DEFAULT '1' COMMENT '是否可见: 1=可见, 0=隐藏',
  `content_data` JSON NOT NULL COMMENT '区块专属详细配置JSON',
  `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP() COMMENT '创建时间',
  `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP() ON UPDATE CURRENT_TIMESTAMP() COMMENT '更新时间',
  PRIMARY KEY (`section_id`),
  INDEX `idx_page_order` (`page_id`, `sort_order`),
  `revision` INT NOT NULL DEFAULT 1 COMMENT '新增，页面修订',
  `version` BIGINT NOT NULL DEFAULT 0 COMMENT '新增，并发编辑',
  INDEX `idx_section_revision` (`page_id`, `revision`, `sort_order`),
  CONSTRAINT `fk_ref_115` FOREIGN KEY (`page_id`) REFERENCES `doupi_cms_page` (
    `page_id`
  ) ON DELETE RESTRICT ON UPDATE RESTRICT
)
ENGINE=InnoDB
DEFAULT CHARACTER SET=utf8mb4
COLLATE=utf8mb4_unicode_ci
COMMENT='官网页面动态区块表';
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

## 5. 代码实现骨架

实际分层入口（与工程同步，不再复制独立参考项目）：

- Controller：[PublicCmsV1Controller](../../doupi-server/doupi-cms/src/main/java/com/doupi/cms/controller/PublicCmsV1Controller.java)、[MiniPublicController](../../doupi-server/doupi-recruit/src/main/java/com/doupi/recruit/controller/MiniPublicController.java)。GET 匿名白名单仅公开路径；响应禁止缓存，异常统一封装。
- Service：[PublicCmsService](../../doupi-server/doupi-cms/src/main/java/com/doupi/cms/service/PublicCmsService.java)、[MiniPublicService](../../doupi-server/doupi-recruit/src/main/java/com/doupi/recruit/service/MiniPublicService.java)、[AppointmentRules](../../doupi-server/doupi-recruit/src/main/java/com/doupi/recruit/service/AppointmentRules.java)。只返回白名单，正文转换纯文本，图片限学校公开素材目录。
- Mapper：[PublicCmsMapper.xml](../../doupi-server/doupi-cms/src/main/resources/mapper/cms/PublicCmsMapper.xml)、[MiniPublicMapper.xml](../../doupi-server/doupi-recruit/src/main/resources/mapper/recruit/MiniPublicMapper.xml)。文章 status=0 且 published_at 不晚于 UTC 当前时刻；页面正式修订与区块修订一致；校区 published=1。

```java
// Controller -> Service -> Mapper；签名以以上实际源码为准
Map<String,Object> site();
Map<String,Object> articles(String kind, long after, int limit);
Map<String,Object> page(String slug); // 只读事务，一致读取页面和区块
AppointmentRules rules();            // 配置缺失/非法抛503
```

发布行为：现有 CMS 编辑服务同事务维护 revision/version/published_at；页面区块修改先作废根发布修订，管理员正式发布页面时对齐区块。历史 status=0 不自动补造发布时间，学校须审阅后重新发布。公开端不依赖旧缓存。

## 6. 边界与异常场景处理

- 公共响应不得含对象存储私有key、员工手机号、密码、draft、原稿URL；静态公开图片与办公原稿分开。
- 公开空列表明确无内容；规则空缺503，不能生成默认开放日或展示虚构最新资讯。
- 内容发布后清理现有公开缓存；参考服务直接查库确保后台更正立即可见，未来缓存必须以发布版本为键并在发布后失效。
- 云存储fileID逐项盘点和回归后迁移；真机弱网、图片失效、文章为空均有可见错误，不把加载占位当真实内容。

### 实际验证与需要你手动完成

本地验证、隔离MySQL、正式库迁移、配置、线上联调、真机验收分开记录，见[实施记录](../../docs/engineering/2026-11-12-公开信息与预约实施记录.md)。本模块不因代码或本地测试通过而勾选完成。

- 必做：学校开发/运维按实施记录顺序备份并执行增量SQL、注入身份配置、配置员工邀请权限与校区范围、审核公开内容、发布配套后端和小程序，在两台真机验证。
- 按需：处理历史公共图片及旧码更换；迁移失败时按记录恢复同次备份并核对部分DDL，不盲目重跑。
- 已核实：MINI-02正式增量已执行；MINI-03/04仅隔离演练，正式库待手工执行；本次无后端部署或重启。
