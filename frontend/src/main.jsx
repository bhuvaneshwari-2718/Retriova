import React, { useEffect, useRef, useState } from 'react';
import { createRoot } from 'react-dom/client';
import { BrowserRouter, Link, NavLink, Outlet, Route, Routes, useLocation } from 'react-router-dom';
import { Activity, ArrowRight, ArrowUpRight, CircuitBoard, FlaskConical, GitCompareArrows, History,
  LayoutDashboard, Menu, Plug, RotateCcw, ShoppingCart, X } from 'lucide-react';
import { api } from './api';
import { ErrorNotice } from './ui';
import { Checkout, Comparison, Dashboard, Details, HistoryPage, Lab, Timeline } from './pages';
import { ConnectedDetails, IntegrationDetails, IntegrationHub } from './integrations';
import './styles.css';
import './upgrade.css';

const links = [
  [LayoutDashboard, 'Dashboard', '/dashboard'],
  [Plug, 'Integration Hub', '/integrations'],
  [FlaskConical, 'Simulation Lab', '/lab'],
  [ShoppingCart, 'Sample Checkout', '/checkout'],
  [GitCompareArrows, 'Recovery Comparison', '/comparison'],
  [Activity, 'Request Timeline', '/timeline'],
  [History, 'Experiment History', '/history'],
];

function Brand() {
  return <Link className="brand" to="/"><span className="brand-mark"><RotateCcw size={20}/></span>Retriova<span className="brand-dot">.</span></Link>;
}

function Landing() {
  return <div className="landing"><nav className="site-nav"><Brand/><Link className="button secondary" to="/dashboard">Dashboard <ArrowUpRight size={17}/></Link></nav>
    <main className="landing-main"><div className="landing-copy">
      <div className="eyebrow"><span className="dot"/> API FAILURE &amp; RECOVERY LAB</div>
      <h1>Find out what<br/><em>survives a retry.</em></h1>
      <p>Run controlled API failures against the built-in checkout or connect an approved application. Inspect HTTP attempts, replay behavior and verified records.</p>
      <div className="actions"><Link className="button primary" to="/lab">Try built-in demo <ArrowRight size={18}/></Link><Link className="button secondary" to="/integrations"><Plug size={17}/> Connect an application</Link></div>
    </div>
    <div className="flow panel" aria-label="Protected retry example">
      <div className="flow-title"><CircuitBoard size={19}/> <strong>Protected retry</strong><span>EXAMPLE</span></div>
      {[
        ['01', 'POST /api/orders', 'Client sends the order', 'REQUEST'],
        ['02', 'Transaction committed', 'MySQL persists the order', 'COMMIT'],
        ['03', 'Response lost', 'Client sees a simulated timeout', '504'],
        ['04', 'Same key, same order', 'Retry returns the original ID', '200'],
      ].map(([number, title, text, status]) => <div className="flow-row" key={number}>
        <span className={`flow-number step-${number}`}>{number}</span><div><strong>{title}</strong><small>{text}</small></div>
        <span className={`flow-status step-${number}`}>{status}</span>
      </div>)}
    </div></main>
    <footer className="site-footer"><span>Retriova · API Recovery Lab</span><span>Spring Boot <b>·</b> MySQL <b>·</b> MongoDB <b>·</b> React</span></footer>
  </div>;
}

function ResetDialog({ busy, error, onClose, onReset }) {
  const dialog = useRef(null);
  useEffect(() => {
    const element = dialog.current;
    element.showModal();
    return () => element.close();
  }, []);
  return <dialog ref={dialog} className="panel modal" role="alertdialog" aria-labelledby="reset-title"
    onCancel={event => { event.preventDefault(); if (!busy) onClose(); }}>
    <h2 id="reset-title">Reset this workspace?</h2><p>This deletes this workspace’s integrations, demo orders, experiment history, timelines and reference orders.</p>
    {error && <ErrorNotice error={error}/>}
    <div className="actions"><button autoFocus className="button secondary" disabled={busy} onClick={onClose}>Cancel</button>
      <button className="button danger" disabled={busy} onClick={onReset}>{busy ? 'Resetting…' : 'Reset demo data'}</button></div>
  </dialog>;
}

function Workspace() {
  const { pathname } = useLocation();
  const [menu, setMenu] = useState(false);
  const [confirm, setConfirm] = useState(false);
  const [resetting, setResetting] = useState(false);
  const [error, setError] = useState(null);
  const [revision, setRevision] = useState(0);
  const section = links.find(([, , path]) => pathname.startsWith(path))?.[1] ?? 'Workspace';

  async function reset() {
    setResetting(true);
    setError(null);
    try {
      await api('/demo', { method: 'DELETE' });
      setRevision(value => value + 1);
      setConfirm(false);
    } catch (failure) {
      setError(failure);
    } finally {
      setResetting(false);
    }
  }

  return <div className="workspace">
    <aside id="sidebar" className={menu ? 'sidebar open' : 'sidebar'}><Brand/><p className="nav-label">WORKSPACE</p>
      <nav aria-label="Workspace">{links.map(([Icon, name, path]) => <NavLink key={path} to={path} onClick={() => setMenu(false)}><Icon size={18}/>{name}</NavLink>)}</nav>
      <div className="sidebar-footer"><button className="button ghost" onClick={() => { setError(null); setConfirm(true); setMenu(false); }}><RotateCcw size={16}/> Reset demo data</button></div>
    </aside>
    {menu && <button className="scrim" aria-label="Close navigation" onClick={() => setMenu(false)}/>}
    <div className="workspace-body">
      <div className="topbar"><button className="icon-button mobile-menu" aria-label={menu ? 'Close navigation' : 'Open navigation'} aria-expanded={menu} aria-controls="sidebar" onClick={() => setMenu(!menu)}>{menu ? <X size={22}/> : <Menu size={22}/>}</button>
        <span className="breadcrumb">Workspace <span>/</span> {section}</span><span className="environment"><span className="dot"/> Demo workspace</span>
      </div>
      <main className="content"><Outlet key={revision}/></main>
    </div>
    {confirm && <ResetDialog busy={resetting} error={error} onClose={() => setConfirm(false)} onReset={reset}/>}
  </div>;
}

export function App() {
  return <Routes><Route index element={<Landing/>}/>
    <Route element={<Workspace/>}>
      <Route path="dashboard" element={<Dashboard/>}/>
      <Route path="integrations" element={<IntegrationHub/>}/>
      <Route path="integrations/:id" element={<IntegrationDetails/>}/>
      <Route path="connected-runs/:id" element={<ConnectedDetails/>}/>
      <Route path="lab" element={<Lab/>}/>
      <Route path="checkout" element={<Checkout/>}/>
      <Route path="comparison" element={<Comparison/>}/>
      <Route path="timeline" element={<Timeline/>}/>
      <Route path="history" element={<HistoryPage/>}/>
      <Route path="history/:id" element={<Details/>}/>
    </Route>
    <Route path="*" element={<main className="not-found"><h1>Page not found</h1><Link className="button primary" to="/dashboard">Return to dashboard</Link></main>}/>
  </Routes>;
}

createRoot(document.getElementById('root')).render(<React.StrictMode><BrowserRouter><App/></BrowserRouter></React.StrictMode>);
