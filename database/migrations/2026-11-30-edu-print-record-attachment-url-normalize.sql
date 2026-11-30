-- =============================================================================
-- 增量数据清洗脚本：统一 edu_print_record.attachment 历史本站链接为 https://doupi.cloud/profile/...
-- 日期：2026-11-30
-- 目标库：业务主库（doupi）
-- 说明：
--   1. 可重复执行（幂等），仅将历史 http://doupi.cloud/profile/...、http://101.43.58.160/profile/...
--      及相对路径 /profile/... 规范为统一的 https://doupi.cloud/profile/...；
--   2. 不改动外部网盘链接，也不删除历史未上传的 files/file_... 痕迹（末尾附排查查询语句）。
-- 执行前备份：
--   CREATE TABLE edu_print_record_bak_20261130_url AS SELECT print_id, attachment FROM edu_print_record WHERE attachment IS NOT NULL AND attachment <> '';
-- =============================================================================

UPDATE edu_print_record
SET attachment = CONCAT('https://doupi.cloud', SUBSTRING(attachment, LOCATE('/profile/', attachment)))
WHERE attachment IS NOT NULL
  AND (
    attachment LIKE 'http://doupi.cloud/profile/%'
    OR attachment LIKE 'http://www.doupi.cloud/profile/%'
    OR attachment LIKE 'http://101.43.58.160/profile/%'
    OR attachment LIKE 'https://101.43.58.160/profile/%'
  );

UPDATE edu_print_record
SET attachment = CONCAT('https://doupi.cloud', attachment)
WHERE attachment LIKE '/profile/%';

-- 执行后检查（参考查询）：
-- 1) 核对是否仍有非规范 HTTP/IP 链接（预期返回 0）：
--    SELECT COUNT(*) FROM edu_print_record WHERE attachment LIKE 'http://doupi.cloud/profile/%' OR attachment LIKE 'http://101.43.58.160/profile/%' OR attachment LIKE '/profile/%';
-- 2) 列出历史受旧 Bug 影响未上传到服务器的微信本地路径记录（这些文件仅存在于当时导出的本地电脑文件夹中，需在文印登记编辑页重新上传原稿）：
--    SELECT print_id, print_name, teacher_name, print_time, attachment FROM edu_print_record WHERE del_flag = '0' AND attachment LIKE 'files/%' ORDER BY print_time DESC;
