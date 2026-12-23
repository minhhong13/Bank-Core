import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { createRequire } from 'node:module'
import { test } from 'node:test'

const ts = createRequire(import.meta.url)('typescript')
const source = await readFile(new URL('../src/utils/reportPresentation.ts', import.meta.url), 'utf8')
const js = ts.transpileModule(source, { compilerOptions: { module: ts.ModuleKind.ES2022, target: ts.ScriptTarget.ES2022 } }).outputText
const { reportControls, reportTypeOptions, reportStatusOptions, reportValueLabel, csvCell } = await import(
  `data:text/javascript;base64,${Buffer.from(js).toString('base64')}`
)

test('report controls match the filters supported by each query', () => {
  assert.equal(Object.keys(reportControls).length, 12)
  assert.equal(reportControls.accounts.type, 'account')
  assert.equal(reportControls.transactions.type, 'transaction')
  assert.equal(reportControls['transactions-by-type'].dates, undefined)
  assert.equal(reportControls['account-statement'].account, true)
  assert.ok(!reportTypeOptions.account.some(([value]) => value === 'NAP_TIEN'))
  assert.ok(!reportStatusOptions.customer.some(([value]) => value === 'DONG'))
})

test('labels translate codes only in the intended columns', () => {
  assert.equal(reportValueLabel('trangThai', 'HOAT_DONG'), 'Hoạt động')
  assert.equal(reportValueLabel('loaiGd', 'NAP_TIEN'), 'Nạp tiền')
  assert.equal(reportValueLabel('loaiButToan', 'NO'), 'Nợ')
  assert.equal(reportValueLabel('hoTen', 'NO'), 'NO')
})

test('CSV escapes quotes and prevents spreadsheet formulas', () => {
  assert.equal(csvCell('a"b'), '"a""b"')
  for (const value of ['=1+1', ' +SUM(A1)', '@command', '-1+2', '\ttext']) {
    assert.ok(csvCell(value).startsWith('"\''))
  }
  assert.equal(csvCell('Khách hàng'), '"Khách hàng"')
})
