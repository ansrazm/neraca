import { useState } from 'react'
import { createAccount, getAccount, transfer, explain, uuid, F } from './api.js'

const rp = (n) => (n == null ? '-' : new Intl.NumberFormat('id-ID').format(n))

export default function App() {
  const [accts, setAccts] = useState({}) // id -> {owner, balance}
  const [log, setLog] = useState([])
  const [last, setLast] = useState(null) // transfer terakhir, untuk replay
  const say = (status, text) => setLog((l) => [{ t: new Date().toLocaleTimeString('id-ID'), status, text }, ...l].slice(0, 30))

  const refresh = async (id) => {
    const r = await getAccount(id)
    if (r.ok) setAccts((a) => ({ ...a, [id]: { owner: F.owner(r.data), balance: F.balance(r.data) } }))
    else say(r.status, `GET /accounts/${id}: ${explain(r)}`)
    return r
  }

  return (
    <main>
      <header>
        <h1>Neraca</h1>
        <p>Buku besar double-entry. Coba transfer, kirim ulang dengan key yang sama, lalu uji dari banyak arah sekaligus.</p>
      </header>
      <div className="grid">
        <Accounts accts={accts} refresh={refresh} say={say} setAccts={setAccts} />
        <Transfer accts={accts} refresh={refresh} say={say} last={last} setLast={setLast} />
      </div>
      <Stress accts={accts} refresh={refresh} say={say} />
      <section>
        <h2>Catatan sesi</h2>
        {log.length === 0 && <p className="mute">Belum ada aktivitas. Buat akun dulu.</p>}
        <ul className="log">{log.map((l, i) => <li key={i} className={l.status < 300 ? 'ok' : 'bad'}><b>{l.status}</b> {l.text}<time>{l.t}</time></li>)}</ul>
      </section>
    </main>
  )
}

function Accounts({ accts, refresh, say }) {
  const [owner, setOwner] = useState('')
  const [bal, setBal] = useState('1000000')
  const [lookup, setLookup] = useState('')
  const create = async (e) => {
    e.preventDefault()
    const r = await createAccount(owner, bal)
    say(r.status, `Buat akun ${owner}: ${explain(r)}`)
    if (r.ok) { const id = F.id(r.data); if (id != null) await refresh(id) }
  }
  return (
    <section>
      <h2>Akun</h2>
      <form onSubmit={create}>
        <label>Pemilik<input value={owner} onChange={(e) => setOwner(e.target.value)} required /></label>
        <label>Saldo awal<input type="number" min="0" value={bal} onChange={(e) => setBal(e.target.value)} /></label>
        <button>Buat akun</button>
      </form>
      <form onSubmit={(e) => { e.preventDefault(); refresh(lookup.trim()) }} className="row">
        <input placeholder="Cari akun dengan ID" value={lookup} onChange={(e) => setLookup(e.target.value)} />
        <button className="ghost">Muat</button>
      </form>
      <table>
        <thead><tr><th>ID</th><th>Pemilik</th><th className="r">Saldo</th><th /></tr></thead>
        <tbody>
          {Object.entries(accts).map(([id, a]) => (
            <tr key={id}><td className="id">{id}</td><td>{a.owner}</td><td className="r">{rp(a.balance)}</td>
              <td><button className="ghost" onClick={() => refresh(id)}>Segarkan</button></td></tr>
          ))}
        </tbody>
      </table>
      {Object.keys(accts).length === 0 && <p className="mute">Belum ada akun dimuat.</p>}
    </section>
  )
}

function Transfer({ accts, refresh, say, last, setLast }) {
  const ids = Object.keys(accts)
  const [from, setFrom] = useState('')
  const [to, setTo] = useState('')
  const [amt, setAmt] = useState('100000')
  const [key, setKey] = useState(uuid())

  const run = async (f, t, a, k, label) => {
    const r = await transfer(f, t, a, k)
    say(r.status, `${label} ${f} → ${t} Rp${rp(a)}: ${explain(r)}`)
    await Promise.all([refresh(f), refresh(t)])
  }
  const send = (e) => { e.preventDefault(); setLast({ from, to, amt, key }); run(from, to, amt, key, 'Transfer'); }
  return (
    <section>
      <h2>Transfer</h2>
      <form onSubmit={send}>
        <label>Dari<select value={from} onChange={(e) => setFrom(e.target.value)} required><option value="">Pilih akun</option>{ids.map((i) => <option key={i}>{i}</option>)}</select></label>
        <label>Ke<select value={to} onChange={(e) => setTo(e.target.value)} required><option value="">Pilih akun</option>{ids.map((i) => <option key={i}>{i}</option>)}</select></label>
        <label>Jumlah<input type="number" min="1" value={amt} onChange={(e) => setAmt(e.target.value)} /></label>
        <label>Idempotency-Key<span className="row"><input value={key} onChange={(e) => setKey(e.target.value)} /><button type="button" className="ghost" onClick={() => setKey(uuid())}>Key baru</button></span></label>
        <button>Kirim transfer</button>
      </form>
      <div className="replay">
        <p>Uji idempotency pada transfer terakhir{last ? '' : ' (kirim satu transfer dulu)'}:</p>
        <button className="ghost" disabled={!last} onClick={() => run(last.from, last.to, last.amt, last.key, 'Kirim ulang, key & isi sama:')}>Kirim ulang, isi sama</button>
        <button className="ghost" disabled={!last} onClick={() => run(last.from, last.to, Number(last.amt) + 1, last.key, 'Key sama, isi beda:')}>Key sama, isi beda</button>
      </div>
    </section>
  )
}

function Stress({ accts, refresh, say }) {
  const ids = Object.keys(accts)
  const [a, setA] = useState('')
  const [b, setB] = useState('')
  const [n, setN] = useState(50)
  const [res, setRes] = useState(null)
  const [busy, setBusy] = useState(false)

  const go = async () => {
    setBusy(true); setRes(null)
    const [ra, rb] = await Promise.all([refresh(a), refresh(b)])
    const total0 = F.balance(ra.data) + F.balance(rb.data)
    const t0 = performance.now()
    const jobs = Array.from({ length: n }, (_, i) => (i % 2 ? transfer(a, b, 1000, uuid()) : transfer(b, a, 1000, uuid())))
    const out = await Promise.all(jobs)
    const ms = Math.round(performance.now() - t0)
    const [sa, sb] = await Promise.all([refresh(a), refresh(b)])
    const total1 = F.balance(sa.data) + F.balance(sb.data)
    const by = {}
    out.forEach((r) => (by[r.status] = (by[r.status] || 0) + 1))
    setRes({ total0, total1, by, ms })
    say(200, `Uji konkurensi ${n} transfer bolak-balik ${a} ↔ ${b}: total ${total0 === total1 ? 'tetap' : 'BERUBAH'}`)
    setBusy(false)
  }
  return (
    <section className="stress">
      <h2>Uji konkurensi</h2>
      <p className="mute">Menembak transfer Rp1.000 bolak-balik antara dua akun secara bersamaan. Kalau ledger benar, total saldo tidak berubah dan semua request selesai.</p>
      <div className="row">
        <select value={a} onChange={(e) => setA(e.target.value)}><option value="">Akun A</option>{ids.map((i) => <option key={i}>{i}</option>)}</select>
        <select value={b} onChange={(e) => setB(e.target.value)}><option value="">Akun B</option>{ids.map((i) => <option key={i}>{i}</option>)}</select>
        <input type="number" min="2" max="500" value={n} onChange={(e) => setN(Number(e.target.value))} style={{ width: 90 }} />
        <button disabled={!a || !b || a === b || busy} onClick={go}>{busy ? 'Berjalan…' : 'Jalankan'}</button>
      </div>
      {res && (
        <div className={'verdict ' + (res.total0 === res.total1 ? 'ok' : 'bad')}>
          <div><span>Total sebelum</span><b>{rp(res.total0)}</b></div>
          <div><span>Total sesudah</span><b>{rp(res.total1)}</b></div>
          <div><span>Selesai dalam</span><b>{res.ms} ms</b></div>
          <div><span>Status</span><b>{Object.entries(res.by).map(([s, c]) => `${s}×${c}`).join('  ')}</b></div>
        </div>
      )}
    </section>
  )
}
