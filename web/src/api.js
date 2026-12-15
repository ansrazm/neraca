// Satu-satunya tempat yang tahu bentuk request/response backend.
// Kalau nama field di Swagger beda, ubah di sini saja.
export const F = {
  accountBody: (owner, balance) => ({ owner, initialBalance: balance }),
  transferBody: (from, to, amount) => ({ fromAccountId: from, toAccountId: to, amount }),
  id: (a) => a.id,
  owner: (a) => a.owner ?? a.name ?? '',
  balance: (a) => a.balance,
}

async function call(method, url, body, headers = {}) {
  const res = await fetch(url, {
    method,
    headers: { 'Content-Type': 'application/json', ...headers },
    body: body ? JSON.stringify(body) : undefined,
  })
  const text = await res.text()
  let data = null
  try { data = text ? JSON.parse(text) : null } catch { data = { detail: text } }
  return { ok: res.ok, status: res.status, data }
}

export const createAccount = (owner, balance) => call('POST', '/accounts', F.accountBody(owner, Number(balance)))
export const getAccount = (id) => call('GET', `/accounts/${encodeURIComponent(id)}`)
export const transfer = (from, to, amount, key) =>
  call('POST', '/transfers', F.transferBody(from, to, Number(amount)), { 'Idempotency-Key': key })

const PROBLEM = {
  400: 'Input tidak valid',
  404: 'Akun tidak ditemukan',
  409: 'Key dipakai ulang dengan isi berbeda (atau akun duplikat)',
  422: 'Saldo tidak cukup',
}
export const explain = (r) =>
  r.ok ? 'Berhasil' : `${PROBLEM[r.status] ?? 'Gagal'}${r.data?.detail ? ` — ${r.data.detail}` : ''}`
export const uuid = () => crypto.randomUUID()
