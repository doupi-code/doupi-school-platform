import importlib.util
from pathlib import Path
import unittest

spec = importlib.util.spec_from_file_location('checker', Path(__file__).resolve().parents[1] / 'scripts/check-project-docs.py')
checker = importlib.util.module_from_spec(spec)
spec.loader.exec_module(checker)


def sample(done=False):
    rows = []
    for prefix, count in [('MINI', 11), ('ADM', 22), ('WEB', 3), ('APP', 6)]:
        for number in range(1, count + 1):
            complete = done and prefix == 'MINI' and number == 1
            rows.append(f'- [{"x" if complete else " "}] **[{prefix}-{number:02} 模块](file.md)**【{"已完成" if complete else "未完成"}】。完成日期：{"2026-01-01" if complete else "—"}；验收证据：[实际验证](evidence.md)。')
    return f'已完成{int(done)}个，未完成{42-int(done)}个\n' + '\n'.join(rows)


class PlanStateTest(unittest.TestCase):
    def test_current_unaccepted_state(self):
        self.assertEqual([], checker.plan_errors(sample()))
    def test_one_accepted_module(self):
        self.assertEqual([], checker.plan_errors(sample(True)))
    def test_missing_evidence(self):
        self.assertTrue(checker.plan_errors(sample(True).replace('[实际验证](evidence.md)', '—')))
    def test_invalid_date(self):
        self.assertTrue(checker.plan_errors(sample(True).replace('2026-01-01', '2026-02-30')))
    def test_stale_summary(self):
        self.assertTrue(checker.plan_errors(sample(True).replace('已完成1个，未完成41个', '已完成0个，未完成42个')))


if __name__ == '__main__':
    unittest.main()
