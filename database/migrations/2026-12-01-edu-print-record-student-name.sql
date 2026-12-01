-- 增量迁移脚本：为文印登记表 edu_print_record 新增申请学生字段 student_name（直接填写，与申请教师至少填一项）
-- 适用环境：MySQL 8.4（InnoDB）
-- 执行前请先备份 edu_print_record 表结构与数据

ALTER TABLE `edu_print_record`
  ADD COLUMN `student_name` varchar(100) COLLATE utf8mb4_unicode_ci DEFAULT '' COMMENT '申请学生姓名（直接填写，与申请教师至少填一项）' AFTER `teacher_id`;
