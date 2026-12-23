"""Check the 12 reference SELECTs against a local model of repository DDL.

Uses SQLite EXPLAIN for name resolution only. It never connects to Oracle or
executes a report query and does not validate Oracle semantics or privileges.
"""
from pathlib import Path
import re
import sqlite3

ROOT = Path(__file__).resolve().parents[2]
CHANGES = ROOT / 'database' / 'changelog' / 'changes'
DDL_FILES = (
    '20261209-01-chi-nhanh.sql', '20261209-03-loai-tai-khoan.sql',
    '20261210-07-khach-hang.sql', '20261210-11-tai-khoan.sql',
    '20261210-13-giao-dich.sql', '20261210-14-but-toan.sql',
    '20261210-16-so-du-cuoi-ngay.sql',
)
VIEW_NAMES = ('v_tai_khoan_cong_khai', 'v_sao_ke', 'v_tong_hop_ngay')
EXPECTED_KEYS = {
    ('khach_hang', 'cn_id', 'chi_nhanh', 'cn_id'),
    ('tai_khoan', 'kh_id', 'khach_hang', 'kh_id'),
    ('tai_khoan', 'ltk_id', 'loai_tai_khoan', 'ltk_id'),
    ('tai_khoan', 'cn_id', 'chi_nhanh', 'cn_id'),
    ('giao_dich', 'cn_id', 'chi_nhanh', 'cn_id'),
    ('giao_dich', 'gd_goc_id', 'giao_dich', 'gd_id'),
    ('but_toan', 'gd_id', 'giao_dich', 'gd_id'),
    ('but_toan', 'tk_id', 'tai_khoan', 'tk_id'),
    ('so_du_cuoi_ngay', 'tk_id', 'tai_khoan', 'tk_id'),
}


def view_columns(name):
    source = (ROOT / 'database' / 'view' / f'{name}.sql').read_text(encoding='utf-8-sig')
    source = re.sub(r'--[^\n]*', '', source)
    selects = list(re.finditer(r'^\s*SELECT\s+', source, re.I | re.M))
    if not selects:
        raise ValueError(f'No SELECT found for {name}')
    projection = re.split(r'^\s*FROM\s+', source[selects[-1].end():], maxsplit=1, flags=re.I | re.M)[0]
    expressions, start, depth = [], 0, 0
    for index, char in enumerate(projection):
        if char == '(':
            depth += 1
        elif char == ')':
            depth -= 1
        elif char == ',' and depth == 0:
            expressions.append(projection[start:index].strip())
            start = index + 1
    expressions.append(projection[start:].strip())
    columns = []
    for expression in expressions:
        alias = re.search(r'(?:\bAS\s+|\.)\s*(\w+)\s*$', expression, re.I)
        if not alias:
            raise ValueError(f'Cannot resolve projection in {name}')
        columns.append(alias[1].lower())
    return columns


def main():
    tables = {}
    keys = set()
    for name in DDL_FILES:
        source = (CHANGES / name).read_text(encoding='utf-8-sig')
        match = re.search(r'CREATE\s+TABLE\s+(\w+)\s*\((.*?)\n\);', source, re.I | re.S)
        if not match:
            raise ValueError(f'Cannot read table definition from {name}')
        columns = re.findall(r'^\s*(\w+)\s+(?:NUMBER|VARCHAR2|CHAR|DATE|TIMESTAMP)\b', match[2], re.I | re.M)
        tables[match[1].lower()] = [column.lower() for column in columns]
        for column, parent, parent_column in re.findall(
                r'FOREIGN\s+KEY\s*\((\w+)\)\s+REFERENCES\s+(\w+)\s*\((\w+)\)', source, re.I):
            keys.add((match[1].lower(), column.lower(), parent.lower(), parent_column.lower()))

    rename = (CHANGES / '20261210-24-doi-ten-cot-khoa-ngoai.sql').read_text(encoding='utf-8-sig')
    rename = re.sub(r'--[^\n]*', '', rename)
    for table, old, new in re.findall(r'ALTER\s+TABLE\s+(\w+)\s+RENAME\s+COLUMN\s+(\w+)\s+TO\s+(\w+)\s*;', rename, re.I):
        if table.lower() in tables:
            columns = tables[table.lower()]
            columns[columns.index(old.lower())] = new.lower()
        keys = {(t, new.lower() if t == table.lower() and c == old.lower() else c,
                 p, new.lower() if p == table.lower() and pc == old.lower() else pc)
                for t, c, p, pc in keys}
    missing = EXPECTED_KEYS - keys
    if missing:
        raise ValueError(f'Missing source foreign keys: {sorted(missing)}')
    print(f'{len(EXPECTED_KEYS)} source foreign-key relationships resolved.')
    views = {name: view_columns(name) for name in VIEW_NAMES}

    with sqlite3.connect(':memory:') as db:
        db.execute("ATTACH DATABASE ':memory:' AS DT08_OWNER")
        for function in ('NVL', 'TO_CHAR', 'TRUNC'):
            db.create_function(function, -1, lambda *args: None)
        for table, columns in {**tables, **views}.items():
            db.execute(f'CREATE TABLE DT08_OWNER.{table} ({", ".join(columns)})')

        document = (ROOT / 'web' / 'REPORT_SQL.md').read_text(encoding='utf-8-sig')
        queries = re.findall(r'```sql\s*\n(.*?)\n```', document, re.I | re.S)
        if len(queries) != 12:
            raise ValueError(f'Expected 12 SQL blocks, found {len(queries)}')
        for number, sql in enumerate(queries, 1):
            if not re.match(r'\s*SELECT\b', sql, re.I):
                raise ValueError(f'Report {number} must start with SELECT')
            binds = {key: None for key in re.findall(r':(\w+)', sql)}
            try:
                db.execute('EXPLAIN ' + sql, binds).fetchall()
            except sqlite3.Error as error:
                raise ValueError(f'Report {number}: {error}') from error
            print(f'Report {number:02d} — source names resolved')
    print('12/12 source checks passed. Oracle execution and grants remain unverified.')


if __name__ == '__main__':
    main()
