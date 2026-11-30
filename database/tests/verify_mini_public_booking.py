"""MySQL 8.4 rehearsal against a disposable restored database, using the actual Mapper XML.

python verify_mini_public_booking.py --root <repo> --defaults-file <protected.cnf>
    --database doupi_audit_<unique suffix>
Never point this at a production database. No business values or credentials are printed.
"""
import argparse
import concurrent.futures
import hashlib
import json
from pathlib import Path
import re
import subprocess
import threading
import uuid
import xml.etree.ElementTree as ET


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--root', type=Path, required=True)
    parser.add_argument('--defaults-file', required=True)
    parser.add_argument('--database', required=True)
    args = parser.parse_args()
    if not re.fullmatch(r'doupi_(audit|test)_[a-zA-Z0-9_]+', args.database):
        raise SystemExit('Refusing non-isolated database name')
    base = ['mysql', '--defaults-extra-file=' + args.defaults_file, '--batch', '--skip-column-names', '--unbuffered', args.database]

    class Session:
        def __init__(self):
            self.process = subprocess.Popen(base, stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
        def run(self, sql):
            marker = 'END_' + uuid.uuid4().hex
            self.process.stdin.write(sql.rstrip(';') + ";\nSELECT '" + marker + "';\n")
            self.process.stdin.flush()
            rows = []
            while True:
                line = self.process.stdout.readline()
                if not line:
                    error = self.process.stderr.read()
                    code = re.search(r'ERROR\s+(\d+)', error)
                    raise AssertionError('MySQL statement failed: ' + (code.group(1) if code else 'connection ended'))
                line = line.rstrip('\r\n')
                if line == marker:
                    return rows
                rows.append(line)
        def close(self):
            if self.process.poll() is None:
                self.process.stdin.close()
                self.process.wait(timeout=10)

    def quoted(value):
        if value is None:
            return 'NULL'
        if isinstance(value, (int, float)):
            return str(value)
        # Test values are bound as hex UTF-8 literals, never interpolated SQL syntax.
        return "_utf8mb4 X'" + str(value).encode().hex() + "'"

    resources = args.root / 'doupi-server'
    def mapper(module, name):
        directory = 'cms' if module == 'doupi-cms' else 'recruit'
        return ET.parse(resources / module / 'src/main/resources/mapper' / directory / (name + '.xml')).getroot()
    booking = mapper('doupi-recruit', 'VisitorAppointmentMapper')
    identity = mapper('doupi-recruit', 'MiniIdentityMapper')
    cms = mapper('doupi-cms', 'PublicCmsMapper')
    invitations = mapper('doupi-recruit', 'RecruitInvitationMapper')
    legacy = mapper('doupi-recruit', 'RecruitLegacyWriteMapper')
    def statement(root, name, values):
        node = next(n for n in root if n.get('id') == name)
        def render(n):
            text = n.text or ''
            for child in n:
                if child.tag == 'include':
                    text += render(next(x for x in root if x.get('id') == child.get('refid')))
                elif child.tag == 'if':
                    if values.get(child.get('test')) or child.get('test') == "action == '" + str(values.get('action')) + "'":
                        text += render(child)
                else:
                    raise AssertionError('Unsupported test XML tag ' + child.tag)
                text += child.tail or ''
            return text
        return re.sub(r'#\{([^},]+)(?:,[^}]+)?\}', lambda m: quoted(values[m.group(1)]), render(node))

    session = Session()
    suffix = uuid.uuid4().hex[:12]
    campus = 'audit_' + suffix
    secret = hashlib.sha256(suffix.encode()).hexdigest()
    session.run("INSERT INTO sys_external_identity(provider,app_id,subject_id,link_status,created_at) VALUES ('WECHAT','audit'," + quoted(suffix) + ",'VISITOR',UTC_TIMESTAMP(3))")
    visitor = int(session.run('SELECT LAST_INSERT_ID()')[0])
    session.run('INSERT INTO doupi_recruit_campus(campus_id,campus_name,published) VALUES (' + quoted(campus) + ",'Synthetic test campus',1)")
    dept = int(session.run("SELECT dept_id FROM sys_dept WHERE status='0' AND del_flag='0' LIMIT 1")[0])
    session.run("INSERT INTO sys_user(dept_id,user_name,nick_name) VALUES (" + str(dept) + "," + quoted('audit_' + suffix) + ",'Synthetic')")
    staff = int(session.run('SELECT LAST_INSERT_ID()')[0])
    session.run("INSERT INTO sys_role(role_name,role_key,role_sort,data_scope,status) VALUES ('Synthetic'," + quoted(suffix) + ",1,'3','0')")
    role = int(session.run('SELECT LAST_INSERT_ID()')[0])
    session.run('INSERT INTO sys_user_role VALUES (' + str(staff) + ',' + str(role) + ')')
    session.run("INSERT INTO sys_role_menu SELECT " + str(role) + ",menu_id FROM sys_menu WHERE perms='recruit:appointment:invite'")
    session.run('INSERT INTO recruit_campus_scope(campus_id,dept_id) VALUES (' + quoted(campus) + ',' + str(dept) + ')')
    invitation_key = uuid.uuid4().hex
    session.run(statement(invitations, 'insert', dict(user=staff,campus=campus,key=invitation_key)))
    invitation_id = int(session.run('SELECT LAST_INSERT_ID()')[0])
    lookup = dict(key=invitation_key,campus=campus)
    assert session.run(statement(invitations,'active',lookup))
    assert not session.run(statement(invitations,'active',dict(lookup,campus='other')))
    session.run('DELETE FROM recruit_campus_scope WHERE campus_id=' + quoted(campus))
    assert not session.run(statement(invitations,'active',lookup))
    session.run('INSERT INTO recruit_campus_scope(campus_id,dept_id) VALUES (' + quoted(campus) + ',' + str(dept) + ')')
    session.run("UPDATE recruit_invitation SET expires_at=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND WHERE invitation_id=" + str(invitation_id))
    assert not session.run(statement(invitations,'active',lookup))
    session.run("UPDATE recruit_invitation SET expires_at=UTC_TIMESTAMP(3)+INTERVAL 1 DAY,status='REVOKED' WHERE invitation_id=" + str(invitation_id))
    assert not session.run(statement(invitations,'active',lookup))
    session.run("UPDATE recruit_invitation SET status='ACTIVE' WHERE invitation_id=" + str(invitation_id))
    session.run("UPDATE sys_user SET status='1' WHERE user_id=" + str(staff))
    assert not session.run(statement(invitations,'active',lookup))
    session.run("UPDATE sys_user SET status='0' WHERE user_id=" + str(staff))
    assert session.run(statement(invitations,'active',lookup))
    print('PASS invitation wrong campus, withdrawn scope, expiry, revocation and disabled staff are rejected')
    visit = session.run("SELECT DATE_FORMAT(UTC_DATE()+INTERVAL 2 DAY,'%Y-%m-%d')")[0]
    payload = dict(invitation_id=invitation_id, inviter_user_id=staff, appointment_no='AUDIT' + suffix, identity=visitor, proof_hash=secret, openid=suffix, status='PENDING',
                   parentName='Synthetic parent', parentPhone='13800000000', studentName='Synthetic student', studentGrade='Test',
                   campusId=campus, campus_name='Synthetic test campus', visitDate=visit, timeSlot='TEST_SLOT',
                   check_in_code=None, key='audit-key-' + suffix, actor='IDENTITY:' + str(visitor), payload_hash=secret, remark='Synthetic test only')
    barrier = threading.Barrier(2)
    def contender(index):
        s = Session()
        try:
            s.run('SET TRANSACTION ISOLATION LEVEL REPEATABLE READ; START TRANSACTION')
            s.run("SELECT config_id FROM doupi_recruit_config ORDER BY config_id LIMIT 1")
            barrier.wait(timeout=10)
            s.run(statement(booking, 'lockCampus', {'id': campus}))
            occupied = s.run(statement(booking, 'activeIds', {'campus': campus, 'date': visit, 'slot': 'TEST_SLOT'}))
            if occupied:
                s.run('ROLLBACK')
                return 'FULL'
            p = dict(payload, appointment_no=payload['appointment_no'] + str(index), key=payload['key'] + str(index), proof_hash=hashlib.sha256((secret + str(index)).encode()).hexdigest())
            s.run(statement(booking, 'insert', p))
            s.run('COMMIT')
            return 'CREATED'
        finally:
            s.close()
    with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
        results = list(pool.map(contender, [1, 2]))
    assert sorted(results) == ['CREATED', 'FULL'], results
    print('PASS last-place competition after RR snapshot: exactly one creation')
    rowid = int(session.run('SELECT appointment_id FROM doupi_recruit_appointment WHERE campus_id=' + quoted(campus))[0])
    assert not session.run(statement(booking, 'owned', {'id': rowid, 'identity': visitor + 1000000, 'lock': False}))
    print('PASS other identity receives no row')
    # Service transaction rollback must remove command, appointment, audit and notification together.
    session.run('START TRANSACTION')
    cmd = dict(scope=payload['actor'], action='APPOINTMENT_CREATE', key=payload['key'], hash=secret)
    session.run(statement(identity, 'upsertCommand', cmd))
    session.run(statement(booking, 'insert', payload))
    rollback_id = int(session.run('SELECT LAST_INSERT_ID()')[0])
    action = dict(id=rollback_id, identity=visitor, action='CREATE', before=None, after='PENDING', reason='Synthetic')
    session.run(statement(booking, 'audit', action))
    session.run(statement(booking, 'notifyVisitor', dict(id=rollback_id, identity=visitor, title='Synthetic', content='Synthetic')))
    session.run('ROLLBACK')
    for table, condition in [('doupi_recruit_appointment', 'appointment_id=' + str(rollback_id)),
                             ('recruit_appointment_action', 'appointment_id=' + str(rollback_id)),
                             ('recruit_notification', 'appointment_id=' + str(rollback_id)),
                             ('channel_idempotency', 'idempotency_key=' + quoted(payload['key']))]:
        assert session.run('SELECT COUNT(*) FROM ' + table + ' WHERE ' + condition) == ['0']
    print('PASS rollback removes all four business/command facts')
    # Same key has one command slot; persisted receipt contains only appointmentId.
    session.run('START TRANSACTION')
    session.run(statement(identity, 'upsertCommand', cmd))
    command_id = int(session.run(statement(identity, 'lockCommand', cmd))[0].split('\t')[0])
    session.run(statement(identity, 'finishCommand', dict(id=command_id, status=201, result=json.dumps({'appointmentId': str(rowid)}))))
    session.run(statement(identity, 'upsertCommand', cmd))
    assert int(session.run(statement(identity, 'lockCommand', cmd))[0].split('\t')[0]) == command_id
    session.run('ROLLBACK')
    print('PASS original idempotency key reuses the same command row')
    # Cancel and verify contend on the same root lock and expected version.
    session.run('UPDATE doupi_recruit_appointment SET status=\'APPROVED\',check_in_code=\'synthetic-code\' WHERE appointment_id=' + str(rowid))
    barrier = threading.Barrier(2)
    def change(action):
        s = Session()
        try:
            s.run('START TRANSACTION'); barrier.wait(timeout=10)
            s.run(statement(booking, 'owned', {'id': rowid, 'identity': visitor, 'lock': True}))
            if action == 'cancel':
                count = int(s.run(statement(booking, 'cancel', dict(id=rowid, identity=visitor, version=0, reason='Synthetic')) + '; SELECT ROW_COUNT()')[0])
            else:
                count = int(s.run(statement(legacy,'transition',dict(id=rowid,action='VERIFY',after='VERIFIED',before='APPROVED',version=0,reason='Synthetic',user=staff,name='Synthetic')) + '; SELECT ROW_COUNT()')[0])
            s.run('COMMIT'); return count
        finally: s.close()
    with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
        results = list(pool.map(change, ['cancel', 'verify']))
    assert sorted(results) == [0, 1], results
    print('PASS cancellation versus root-lock/version verification: one transition')
    # Publication visibility uses real SQL, not mocked repository assumptions.
    session.run('START TRANSACTION')
    session.run("INSERT INTO doupi_cms_article(title,status,published_at) VALUES ('Synthetic','1',UTC_TIMESTAMP(3))")
    article = int(session.run('SELECT LAST_INSERT_ID()')[0])
    assert not session.run(statement(cms, 'article', {'id': article}))
    session.run("UPDATE doupi_cms_article SET status='0',published_at=UTC_TIMESTAMP(3)+INTERVAL 1 DAY WHERE article_id=" + str(article))
    assert not session.run(statement(cms, 'article', {'id': article}))
    session.run('UPDATE doupi_cms_article SET published_at=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND WHERE article_id=' + str(article))
    assert session.run(statement(cms, 'article', {'id': article}))
    session.run('ROLLBACK')
    print('PASS drafts/future articles hidden; formally published article visible')
    session.close()
    print('PASS all isolated MySQL checks; synthetic fixtures remain only in the disposable database')


if __name__ == '__main__':
    main()
