-- 增量迁移脚本：扩展文印登记表 edu_print_record.class_name 字段长度以支持多选多个班级（顿号分隔）与「全年级」
-- 适用环境：MySQL 8.4（InnoDB）
-- 执行前请先备份 edu_print_record 表结构与数据

ALTER TABLE `edu_print_record`
  MODIFY COLUMN `class_name` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT '' COMMENT '班级名称（支持多选顿号分隔或全年级）';
