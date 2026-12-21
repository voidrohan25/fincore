import React, { useEffect, useState } from 'react';
import {
  ShieldCheck, ArrowLeftRight, FileDown, AlertTriangle, CheckCircle2,
  Building2, Lock, RefreshCw, Bell, Activity, LogOut, Plus
} from 'lucide-react';
import { api } from './api';

interface AuthUser {
  token: string;
  userId: string;
  email: string;
  fullName: string;
  role: string;
}

interface Account {
  id: string;
  accountNumber: string;
  accountType: string;
  balance: number;
  dailyLimit: number;
  status: string;
  currency: string;
}

interface LedgerEntry {
  id: string;
  journalId: string;
  transactionId: string;
  entryType: 'DEBIT' | 'CREDIT';
  amount: number;
  balanceAfter: number;
  description: string;
  createdAt: string;
}

interface FraudAlert {
  id: string;
  transactionId: string;
  severity: string;
  riskScore: number;
  reason: string;
  amount: number;
  status: string;
  createdAt: string;
}

interface ReconciliationReport {
  balanced: boolean;
  accountsChecked: number;
  mismatchesFound: number;
  totalDebits: number;
  totalCredits: number;
  checkedAt: string;
}

export default function App() {
  const [user, setUser] = useState<AuthUser | null>(null);
  const [email, setEmail] = useState('alice@fincore.io');
  const [password, setPassword] = useState('Alice@123');
  const [fullName, setFullName] = useState('');
  const [isRegister, setIsRegister] = useState(false);
  const [error, setError] = useState('');
  const [banner, setBanner] = useState('');

  const [accounts, setAccounts] = useState<Account[]>([]);
  const [selectedAccount, setSelectedAccount] = useState<string>('');
  const [ledger, setLedger] = useState<LedgerEntry[]>([]);
  const [notifications, setNotifications] = useState<any[]>([]);
  const [beneficiaries, setBeneficiaries] = useState<any[]>([]);

  // Transfer form
  const [destNumber, setDestNumber] = useState('FC-1002-0001');
  const [amount, setAmount] = useState('250.00');
  const [description, setDescription] = useState('Invoice settlement');
  const [idempotencyKey, setIdempotencyKey] = useState(() => `idem-${crypto.randomUUID().slice(0, 8)}`);

  // Admin state
  const [tab, setTab] = useState<'banking' | 'admin'>('banking');
  const [fraudAlerts, setFraudAlerts] = useState<FraudAlert[]>([]);
  const [auditLogs, setAuditLogs] = useState<any[]>([]);
  const [recon, setRecon] = useState<ReconciliationReport | null>(null);
  const [breakers, setBreakers] = useState<Record<string, string>>({});

  async function login(e?: React.FormEvent, presetEmail?: string, presetPass?: string) {
    if (e) e.preventDefault();
    setError('');
    try {
      const endpoint = isRegister && !presetEmail ? '/api/auth/register' : '/api/auth/login';
      const body = isRegister && !presetEmail
        ? { email, fullName, password }
        : { email: presetEmail || email, password: presetPass || password };
      const auth = await api<AuthUser>(endpoint, { method: 'POST', body: JSON.stringify(body) });
      setUser(auth);
      setTab(auth.role === 'ROLE_ADMIN' ? 'admin' : 'banking');
    } catch (err: any) {
      setError(err.message);
    }
  }

  async function loadDashboard() {
    if (!user) return;
    try {
      const [accs, notifs, bens] = await Promise.all([
        api<Account[]>('/api/accounts', {}, user.token),
        api<any[]>('/api/notifications', {}, user.token),
        api<any[]>('/api/beneficiaries', {}, user.token),
      ]);
      setAccounts(accs);
      setNotifications(notifs);
      setBeneficiaries(bens);
      if (accs.length > 0 && !selectedAccount) {
        setSelectedAccount(accs[0].id);
      }
      if (user.role === 'ROLE_ADMIN') {
        const [alerts, logs, cb] = await Promise.all([
          api<FraudAlert[]>('/api/admin/fraud-alerts', {}, user.token),
          api<any[]>('/api/admin/audit-logs', {}, user.token),
          api<Record<string, string>>('/api/admin/circuit-breakers', {}, user.token),
        ]);
        setFraudAlerts(alerts);
        setAuditLogs(logs);
        setBreakers(cb);
      }
    } catch (err: any) {
      setError(err.message);
    }
  }

  useEffect(() => {
    if (user) loadDashboard();
  }, [user]);

  useEffect(() => {
    if (user && selectedAccount) {
      api<LedgerEntry[]>(`/api/accounts/${selectedAccount}/ledger`, {}, user.token)
        .then(setLedger)
        .catch(() => {});
    }
  }, [user, selectedAccount]);

  async function handleTransfer(e: React.FormEvent) {
    e.preventDefault();
    if (!user || !selectedAccount) return;
    setError('');
    setBanner('');
    try {
      const res = await api<any>('/api/transactions/transfer', {
        method: 'POST',
        body: JSON.stringify({
          sourceAccountId: selectedAccount,
          destinationAccountNumber: destNumber,
          amount: parseFloat(amount),
          description,
          idempotencyKey,
        }),
      }, user.token);
      setBanner(
        res.idempotentReplay
          ? `Idempotent Replay Detected! Returned cached transaction ${res.referenceCode} without double-charging.`
          : `Transfer ${res.referenceCode} ${res.status} (Saga: ${res.sagaState})`
      );
      await loadDashboard();
      const updatedLedger = await api<LedgerEntry[]>(`/api/accounts/${selectedAccount}/ledger`, {}, user.token);
      setLedger(updatedLedger);
    } catch (err: any) {
      setError(err.message);
    }
  }

  async function runReconciliation() {
    if (!user) return;
    const report = await api<ReconciliationReport>('/api/admin/reconcile', { method: 'POST' }, user.token);
    setRecon(report);
  }

  async function openNewAccount() {
    if (!user) return;
    await api('/api/accounts', {
      method: 'POST',
      body: JSON.stringify({ accountType: 'SAVINGS', initialDeposit: 1000, dailyLimit: 25000 }),
    }, user.token);
    await loadDashboard();
  }

  async function downloadStatement(accId: string) {
    if (!user) return;
    const csv = await api<string>(`/api/accounts/${accId}/statement.csv`, {}, user.token);
    const blob = new Blob([csv], { type: 'text/csv' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `fincore-statement-${accId.slice(0, 8)}.csv`;
    a.click();
  }

  if (!user) {
    return (
      <div className="min-h-screen flex items-center justify-center p-6 bg-gradient-to-br from-slate-950 via-slate-900 to-emerald-950">
        <div className="w-full max-w-md bg-slate-900/90 border border-slate-800 rounded-2xl p-8 shadow-2xl">
          <div className="flex items-center gap-3 mb-6">
            <div className="p-2.5 rounded-xl bg-emerald-500/15 text-emerald-400">
              <Building2 className="w-7 h-7" />
            </div>
            <div>
              <h1 className="text-2xl font-bold tracking-tight">FinCore</h1>
              <p className="text-xs text-slate-400">Distributed Banking & Double-Entry Ledger</p>
            </div>
          </div>

          {error && <div className="mb-4 p-3 rounded-lg bg-rose-500/15 border border-rose-500/30 text-rose-300 text-sm">{error}</div>}

          <form onSubmit={(e) => login(e)} className="space-y-4">
            {isRegister && (
              <input
                className="w-full px-3.5 py-2.5 rounded-lg bg-slate-950 border border-slate-800 text-sm"
                placeholder="Full Name"
                value={fullName}
                onChange={(e) => setFullName(e.target.value)}
                required
              />
            )}
            <input
              className="w-full px-3.5 py-2.5 rounded-lg bg-slate-950 border border-slate-800 text-sm"
              placeholder="Email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              required
            />
            <input
              type="password"
              className="w-full px-3.5 py-2.5 rounded-lg bg-slate-950 border border-slate-800 text-sm"
              placeholder="Password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              required
            />
            <button className="w-full py-2.5 rounded-lg bg-emerald-600 hover:bg-emerald-500 font-medium text-sm transition">
              {isRegister ? 'Create Account' : 'Sign In'}
            </button>
          </form>

          <div className="mt-6 pt-5 border-t border-slate-800">
            <p className="text-xs text-slate-400 mb-2">Quick Demo Accounts:</p>
            <div className="grid grid-cols-3 gap-2">
              <button onClick={() => login(undefined, 'alice@fincore.io', 'Alice@123')} className="px-2 py-1.5 rounded bg-slate-800 hover:bg-slate-700 text-xs">Alice (User)</button>
              <button onClick={() => login(undefined, 'bob@fincore.io', 'Bob@123')} className="px-2 py-1.5 rounded bg-slate-800 hover:bg-slate-700 text-xs">Bob (User)</button>
              <button onClick={() => login(undefined, 'admin@fincore.io', 'Admin@123')} className="px-2 py-1.5 rounded bg-amber-500/20 text-amber-300 hover:bg-amber-500/30 text-xs">Admin</button>
            </div>
            <button onClick={() => setIsRegister(!isRegister)} className="mt-4 text-xs text-emerald-400 hover:underline w-full text-center">
              {isRegister ? 'Already have an account? Sign in' : 'New customer? Register here'}
            </button>
          </div>
        </div>
      </div>
    );
  }

  return (
    <div className="min-h-screen bg-slate-950 text-slate-100">
      <header className="border-b border-slate-800 bg-slate-900/70 backdrop-blur px-6 py-3 flex items-center justify-between">
        <div className="flex items-center gap-3">
          <Building2 className="w-6 h-6 text-emerald-400" />
          <span className="font-bold text-lg">FinCore</span>
          <span className="text-xs px-2 py-0.5 rounded-full bg-emerald-500/15 text-emerald-400 border border-emerald-500/30">
            Double-Entry Ledger
          </span>
        </div>
        <div className="flex items-center gap-4">
          {user.role === 'ROLE_ADMIN' && (
            <div className="flex bg-slate-800 rounded-lg p-0.5 text-xs">
              <button onClick={() => setTab('banking')} className={`px-3 py-1 rounded-md ${tab === 'banking' ? 'bg-slate-700 text-white' : 'text-slate-400'}`}>Banking</button>
              <button onClick={() => setTab('admin')} className={`px-3 py-1 rounded-md ${tab === 'admin' ? 'bg-amber-500/20 text-amber-300' : 'text-slate-400'}`}>Admin & Risk</button>
            </div>
          )}
          <span className="text-sm text-slate-300">{user.fullName}</span>
          <button onClick={() => setUser(null)} className="p-1.5 rounded-lg hover:bg-slate-800 text-slate-400"><LogOut className="w-4 h-4" /></button>
        </div>
      </header>

      <main className="max-w-7xl mx-auto p-6 space-y-6">
        {error && <div className="p-3 rounded-xl bg-rose-500/15 border border-rose-500/30 text-rose-300 text-sm">{error}</div>}
        {banner && <div className="p-3 rounded-xl bg-emerald-500/15 border border-emerald-500/30 text-emerald-300 text-sm flex items-center gap-2"><CheckCircle2 className="w-4 h-4" />{banner}</div>}

        {tab === 'banking' ? (
          <>
            <div className="flex items-center justify-between">
              <h2 className="text-xl font-semibold">My Accounts</h2>
              <button onClick={openNewAccount} className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-emerald-600 hover:bg-emerald-500 text-xs font-medium">
                <Plus className="w-4 h-4" /> Open Savings Account
              </button>
            </div>

            <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
              {accounts.map((a) => (
                <div
                  key={a.id}
                  onClick={() => setSelectedAccount(a.id)}
                  className={`cursor-pointer p-5 rounded-xl border transition ${selectedAccount === a.id ? 'bg-slate-900 border-emerald-500' : 'bg-slate-900/60 border-slate-800 hover:border-slate-700'}`}
                >
                  <div className="flex justify-between items-center mb-2">
                    <span className="text-xs font-mono text-slate-400">{a.accountNumber}</span>
                    <span className={`text-[11px] px-2 py-0.5 rounded-full ${a.status === 'ACTIVE' ? 'bg-emerald-500/15 text-emerald-400' : 'bg-rose-500/15 text-rose-400'}`}>{a.status}</span>
                  </div>
                  <div className="text-2xl font-bold">${Number(a.balance).toLocaleString(undefined, { minimumFractionDigits: 2 })}</div>
                  <div className="mt-3 flex items-center justify-between text-xs text-slate-400">
                    <span>{a.accountType} · Limit ${Number(a.dailyLimit).toLocaleString()}</span>
                    <button onClick={(ev) => { ev.stopPropagation(); downloadStatement(a.id); }} className="flex items-center gap-1 text-emerald-400 hover:underline">
                      <FileDown className="w-3.5 h-3.5" /> CSV
                    </button>
                  </div>
                </div>
              ))}
            </div>

            <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
              <form onSubmit={handleTransfer} className="bg-slate-900 border border-slate-800 rounded-xl p-5 space-y-4">
                <div className="flex items-center gap-2 font-semibold"><ArrowLeftRight className="w-4 h-4 text-emerald-400" /> Idempotent Transfer</div>
                <div>
                  <label className="text-xs text-slate-400">Destination Account Number</label>
                  <input className="mt-1 w-full px-3 py-2 rounded-lg bg-slate-950 border border-slate-800 text-sm font-mono" value={destNumber} onChange={(e) => setDestNumber(e.target.value)} required />
                </div>
                <div>
                  <label className="text-xs text-slate-400">Amount (USD)</label>
                  <input type="number" step="0.01" className="mt-1 w-full px-3 py-2 rounded-lg bg-slate-950 border border-slate-800 text-sm" value={amount} onChange={(e) => setAmount(e.target.value)} required />
                </div>
                <div>
                  <label className="text-xs text-slate-400">Description</label>
                  <input className="mt-1 w-full px-3 py-2 rounded-lg bg-slate-950 border border-slate-800 text-sm" value={description} onChange={(e) => setDescription(e.target.value)} />
                </div>
                <div>
                  <div className="flex justify-between items-center">
                    <label className="text-xs text-slate-400">Idempotency Key</label>
                    <button type="button" onClick={() => setIdempotencyKey(`idem-${crypto.randomUUID().slice(0, 8)}`)} className="text-[11px] text-emerald-400 hover:underline">New Key</button>
                  </div>
                  <input className="mt-1 w-full px-3 py-2 rounded-lg bg-slate-950 border border-slate-800 text-xs font-mono" value={idempotencyKey} onChange={(e) => setIdempotencyKey(e.target.value)} />
                  <p className="text-[11px] text-slate-500 mt-1">Click Send twice with the same key to verify idempotent replay protection.</p>
                </div>
                <button className="w-full py-2.5 rounded-lg bg-emerald-600 hover:bg-emerald-500 text-sm font-medium">Execute Transfer</button>
              </form>

              <div className="lg:col-span-2 bg-slate-900 border border-slate-800 rounded-xl p-5">
                <div className="flex items-center justify-between mb-4">
                  <div className="font-semibold flex items-center gap-2"><Lock className="w-4 h-4 text-emerald-400" /> Immutable Double-Entry Ledger</div>
                  <span className="text-xs text-slate-400">{ledger.length} entries</span>
                </div>
                <div className="overflow-x-auto max-h-80 overflow-y-auto">
                  <table className="w-full text-sm text-left">
                    <thead className="text-xs text-slate-400 border-b border-slate-800">
                      <tr><th className="py-2">Type</th><th>Amount</th><th>Balance After</th><th>Description</th></tr>
                    </thead>
                    <tbody className="divide-y divide-slate-800/60">
                      {ledger.map((e) => (
                        <tr key={e.id}>
                          <td className="py-2.5">
                            <span className={`text-xs px-2 py-0.5 rounded ${e.entryType === 'CREDIT' ? 'bg-emerald-500/15 text-emerald-400' : 'bg-rose-500/15 text-rose-400'}`}>{e.entryType}</span>
                          </td>
                          <td className="font-mono">${Number(e.amount).toFixed(2)}</td>
                          <td className="font-mono text-slate-300">${Number(e.balanceAfter).toFixed(2)}</td>
                          <td className="text-slate-400">{e.description}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </div>
            </div>

            <div className="bg-slate-900 border border-slate-800 rounded-xl p-5">
              <div className="font-semibold flex items-center gap-2 mb-3"><Bell className="w-4 h-4 text-emerald-400" /> Recent Notifications ({notifications.length})</div>
              <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
                {notifications.slice(0, 6).map((n) => (
                  <div key={n.id} className="p-3 rounded-lg bg-slate-950 border border-slate-800 text-xs">
                    <div className="font-semibold text-slate-200">{n.title}</div>
                    <div className="text-slate-400 mt-0.5">{n.message}</div>
                  </div>
                ))}
              </div>
            </div>
          </>
        ) : (
          <div className="space-y-6">
            <div className="flex items-center justify-between bg-slate-900 border border-slate-800 rounded-xl p-5">
              <div>
                <h2 className="text-lg font-semibold flex items-center gap-2"><ShieldCheck className="w-5 h-5 text-emerald-400" /> Ledger Reconciliation & System Health</h2>
                <p className="text-xs text-slate-400">Verifies SUM(CREDIT) == SUM(DEBIT) and every account balance matches its ledger history.</p>
              </div>
              <button onClick={runReconciliation} className="flex items-center gap-2 px-4 py-2 rounded-lg bg-emerald-600 hover:bg-emerald-500 text-sm font-medium">
                <RefreshCw className="w-4 h-4" /> Run Reconciliation
              </button>
            </div>

            {recon && (
              <div className={`p-5 rounded-xl border ${recon.balanced ? 'bg-emerald-950/30 border-emerald-500/40' : 'bg-rose-950/30 border-rose-500/40'}`}>
                <div className="font-semibold">{recon.balanced ? 'BALANCED — Zero Discrepancies' : 'MISMATCH DETECTED'}</div>
                <div className="grid grid-cols-4 gap-4 mt-3 text-sm">
                  <div><span className="text-slate-400 text-xs block">Accounts Checked</span>{recon.accountsChecked}</div>
                  <div><span className="text-slate-400 text-xs block">Mismatches</span>{recon.mismatchesFound}</div>
                  <div><span className="text-slate-400 text-xs block">Total Debits</span>${Number(recon.totalDebits).toLocaleString()}</div>
                  <div><span className="text-slate-400 text-xs block">Total Credits</span>${Number(recon.totalCredits).toLocaleString()}</div>
                </div>
              </div>
            )}

            <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
              <div className="bg-slate-900 border border-slate-800 rounded-xl p-5">
                <div className="font-semibold flex items-center gap-2 mb-3"><AlertTriangle className="w-4 h-4 text-amber-400" /> Fraud Alerts ({fraudAlerts.length})</div>
                <div className="space-y-2 max-h-72 overflow-y-auto">
                  {fraudAlerts.map((f) => (
                    <div key={f.id} className="p-3 rounded-lg bg-slate-950 border border-slate-800 text-xs flex justify-between items-center">
                      <div>
                        <span className="font-semibold text-amber-300">{f.severity} (Score {f.riskScore})</span> — ${Number(f.amount).toLocaleString()}
                        <div className="text-slate-400 mt-0.5">{f.reason}</div>
                      </div>
                      <span className="px-2 py-0.5 rounded bg-slate-800">{f.status}</span>
                    </div>
                  ))}
                  {fraudAlerts.length === 0 && <p className="text-xs text-slate-500">No fraud alerts triggered yet. Try transferring &ge; $10,000.</p>}
                </div>
              </div>

              <div className="bg-slate-900 border border-slate-800 rounded-xl p-5">
                <div className="font-semibold flex items-center gap-2 mb-3"><Activity className="w-4 h-4 text-emerald-400" /> Audit Logs & Circuit Breakers</div>
                <div className="space-y-2 max-h-72 overflow-y-auto">
                  {auditLogs.slice(0, 12).map((l) => (
                    <div key={l.id} className="p-2.5 rounded-lg bg-slate-950 border border-slate-800 text-xs">
                      <span className="font-mono text-emerald-400">{l.action}</span> · {l.actorEmail}
                      <div className="text-slate-400">{l.details}</div>
                    </div>
                  ))}
                </div>
              </div>
            </div>
          </div>
        )}
      </main>
    </div>
  );
}
