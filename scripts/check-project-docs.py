"""Read-only checks for the authoritative plan, source links and embedded target DDL."""
from datetime import date
from pathlib import Path
import re
import sys
from urllib.parse import unquote

ROOT = Path(__file__).resolve().parents[1]
TABLE = re.compile(r'CREATE TABLE\s+`?(\w+)`?\s*\(.*?;(?=\s*(?:\n|$))', re.S)


def plan_errors(text):
    errors = []
    rows = re.findall(r'^- \[([ x])\] \*\*\[(MINI-\d+|ADM-\d+|WEB-\d+|APP-\d+)[^\n]+', text, re.M)
    if len(rows) != 42 or len({row[1] for row in rows}) != 42:
        errors.append('模块必须为42个唯一条目')
    completed = sum(mark == 'x' for mark, _ in rows)
    summary = re.search(r'已完成(\d+)个，未完成(\d+)个', text)
    if not summary or tuple(map(int, summary.groups())) != (completed, 42 - completed):
        errors.append('完成汇总与模块主表不一致')
    for line in text.splitlines():
        if not re.match(r'- \[x\] \*\*\[(MINI|ADM|WEB|APP)-', line):
            continue
        done = re.search(r'完成日期：(\d{4}-\d{2}-\d{2})', line)
        try:
            if not done or date.fromisoformat(done[1]) > date.today():
                raise ValueError()
        except ValueError:
            errors.append('完成日期缺失、非法或在未来')
        if '【已完成】' not in line or not re.search(r'验收证据：\[[^\]]+\]\([^)]+\)', line):
            errors.append('已完成模块缺少状态或验收证据')
    return errors


def normalize_ddl(value):
    # Target foreign keys are appended after table creation; specs may inline them.
    # Compare column definitions, not placement or generated FK names.
    columns = {}
    for line in value.splitlines()[1:]:
        match = re.match(r'\s*`?(\w+)`?\s+((?:BIGINT|INT|SMALLINT|TINYINT|VARCHAR|CHAR|TEXT|LONGTEXT|MEDIUMTEXT|DATETIME|TIMESTAMP|DATE|TIME|DECIMAL|JSON|DOUBLE|FLOAT|BLOB|BIT|BOOLEAN)\b.*)', line, re.I)
        if match:
            definition = re.sub(r"\s+COMMENT\s+'(?:''|[^'])*'", '', match[2], flags=re.I).rstrip(', ')
            columns[match[1]] = re.sub(r'\s+', ' ', definition).strip()
    return columns


def check(root):
    plan = (root / '开发计划.md').read_text(encoding='utf-8-sig')
    errors = plan_errors(plan)
    target = {m[1]: normalize_ddl(m[0]) for m in TABLE.finditer((root / 'database/target/schema.sql').read_text(encoding='utf-8-sig'))}
    files = [root / '开发计划.md'] + list((root / 'development-plan').rglob('*.md')) + list((root / 'docs').rglob('*.md'))
    references = 0
    for file in files:
        content = file.read_text(encoding='utf-8-sig')
        if re.match(r'(MINI|ADM|WEB|APP)-\d+', file.name):
            headings = re.findall(r'^## ([1-6])\.', content, re.M)
            if headings != list('123456'):
                errors.append(f'{file.relative_to(root)}: 模块须保留六节')
        if 'development-plan' in file.parts:
            for match in TABLE.finditer(content):
                references += 1
                if match[1] not in target or normalize_ddl(match[0]) != target[match[1]]:
                    errors.append(f'{file.relative_to(root)}: DDL列定义不同源 {match[1]}')
        without_code = re.sub(r'```.*?```', '', content, flags=re.S)
        for destination in re.findall(r'\[[^\]]*\]\(([^)]+)\)', without_code):
            destination = destination.strip('<>')
            if re.match(r'[a-zA-Z]+:', destination) or destination.startswith('#'):
                continue
            path = unquote(destination.split('#', 1)[0])
            if path and not (file.parent / path).exists():
                errors.append(f'{file.relative_to(root)}: 链接缺失 {path}')
    return errors, len(target), references


if __name__ == '__main__':
    problems, tables, references = check(ROOT)
    for problem in problems:
        print(problem)
    print(f'{"FAIL" if problems else "PASS"}: 42模块；{tables}目标表；{references}模块DDL引用；{len(problems)}错误')
    sys.exit(bool(problems))
