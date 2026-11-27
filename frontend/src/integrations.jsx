import { useState } from 'react';
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { Activity, ArrowRight, ArrowUpRight, Check, Database, GitCompareArrows, Plug, Plus, Server } from 'lucide-react';
import { api, useApi } from './api';
import { Badge, dateTime, Empty, ErrorNotice, Heading, Load, scenarios } from './ui';

const connection = { UNCHECKED: 'Unchecked', CONNECTED: 'Connected', UNREACHABLE: 'Unreachable', MISCONFIGURED: 'Misconfigured' };
const eventTime = new Intl.DateTimeFormat(undefined, { hour: '2-digit', minute: '2-digit', second: '2-digit', fractionalSecondDigits: 3 });
const targetName = { SAMPLE: 'Bundled sample', LOCAL: 'Approved local app' };

function useAction() {
  const [state, setState] = useState({});
  async function execute(task, message) {
    setState({ busy: true });
    try {
      await task();
      setState({ message });
    } catch (error) {
      setState({ error });
    }
  }
  return { ...state, execute };
}

function Feedback({ action }) {
  if (action.error) return <ErrorNotice error={action.error}/>;
  return action.message && <p className="notice success" role="status"><Check size={16}/>{action.message}</p>;
}

function RegistrationForm({ targets, initial, onSave, onCancel, action }) {
  const [selected, setSelected] = useState(initial?.target ?? targets[0]?.id);
  const [name, setName] = useState(initial?.name ?? '');
  const [description, setDescription] = useState(initial?.description ?? '');
  const selectedTarget = targets.find(item => item.id === selected);
  const baseUrl = initial?.baseUrl ?? selectedTarget?.baseUrl ?? '';
  return <form className="panel inset config-form" onSubmit={event => {
    event.preventDefault();
    onSave({ name, description, target: selected, baseUrl });
  }}>
    <h2>{initial ? 'Edit application' : 'Register application'}</h2>
    <label>Application name<input required maxLength="80" value={name} onChange={event => setName(event.target.value)}/></label>
    <label>Description<input maxLength="240" value={description} onChange={event => setDescription(event.target.value)}/></label>
    <label>Approved target<select value={selected} disabled={!!initial} onChange={event => setSelected(event.target.value)}>
      {targets.map(item => <option key={item.id} value={item.id}>{targetName[item.id]}</option>)}
    </select></label>
    <label>Base URL<input readOnly value={baseUrl}/></label>
    <p className="muted">Environments are local demos. The operator controls the allowed origin and route.</p>
    <div className="actions"><button className="button primary" disabled={action.busy}>{initial ? 'Save application' : 'Register application'}</button>
      <button className="button secondary" type="button" onClick={onCancel}>Cancel</button></div>
  </form>;
}

export function IntegrationHub() {
  const apps = useApi('/integrations');
  const targets = useApi('/integration-targets');
  const [adding, setAdding] = useState(false);
  const action = useAction();
  const navigate = useNavigate();

  function sample() {
    action.execute(async () => {
      const app = await api('/integrations/sample', { method: 'PUT' });
      await api(`/integrations/${app.id}/connection`, { method: 'POST' });
      navigate(`/integrations/${app.id}`);
    });
  }

  return <>
    <Heading title="Integration Hub" description="Connect an approved application and collect evidence from real HTTP requests.">
      <button className="button secondary" onClick={() => setAdding(!adding)} aria-expanded={adding}><Plus size={17}/>Add application</button>
    </Heading>
    <section className="panel inset onboard">
      <div className="chip teal"><Server size={20}/></div><div><h2>Connect the reference application</h2>
        <p>Retriova connects to an independent Spring Boot order API. Two saved profiles let you compare unsafe and protected retries immediately.</p></div>
      <button className="button primary" disabled={action.busy} onClick={sample}><Plug size={17}/> {action.busy ? 'Connecting…' : 'Connect sample application'}</button>
    </section>
    <Feedback action={action}/>
    {adding && <Load request={targets}>{data => <RegistrationForm targets={data} action={action} onCancel={() => setAdding(false)}
      onSave={input => action.execute(async () => {
        const app = await api('/integrations', { method: 'POST', body: input });
        navigate(`/integrations/${app.id}`);
      })}/>}</Load>}
    <Load request={apps}>{items => items.length ? <div className="app-grid">{items.map(app =>
      <section key={app.id} className="panel inset app-card">
        <div className="section-heading"><div className="chip blue"><Plug size={18}/></div><Badge value={app.connection}/></div>
        <h2>{app.name}</h2><p>{app.description || targetName[app.target]}</p>
        <code>{app.baseUrl}</code><Link className="text-link" to={`/integrations/${app.id}`}>Configure and test <ArrowRight size={16}/></Link>
      </section>)}</div> : <section className="panel"><Empty title="No registered applications" text="Connect the reference application or register an operator-approved local backend."/></section>}</Load>
    <details className="panel inset setup"><summary>Connect an application outside Docker</summary>
      <p>On Docker Desktop, configure <code>RETRIOVA_LOCAL_ORIGIN=http://host.docker.internal:YOUR_PORT</code> in the project’s <code>.env</code> file. Set <code>RETRIOVA_LOCAL_PROBE</code>, <code>RETRIOVA_LOCAL_ENDPOINT</code> and <code>RETRIOVA_LOCAL_METHOD</code> to the exact permitted routes and method. Recreate the API with <code>docker compose up -d api</code>, then register the approved local app.</p>
    </details>
  </>;
}

function ProfileEditor({ app, target, initial, action, onSave, onCancel }) {
  const [form, setForm] = useState(initial ?? {
    name: '', method: target.method, path: target.requestPath, requestJson: target.method === 'POST' ?
      (app.target === 'SAMPLE' ? '{"sku":"SIGNAL","quantity":1}' : '{}') : '',
    keyHeader: target.method === 'POST' ? 'Idempotency-Key' : '', testLabel: '',
  });
  const [error, setError] = useState(null);
  function bind(key) { return { value: form[key], onChange: event => setForm({ ...form, [key]: event.target.value }) }; }
  function submit(event) {
    event.preventDefault();
    setError(null);
    if (form.method === 'POST') {
      try {
        const body = JSON.parse(form.requestJson);
        if (!body || typeof body !== 'object' || Array.isArray(body)) throw new Error();
      } catch {
        setError(new Error('Enter one valid JSON object for the request body.'));
        return;
      }
    }
    const { name, method, path, requestJson, keyHeader, testLabel } = form;
    onSave({ name, method, path, requestJson, keyHeader, testLabel });
  }
  return <form className="panel inset config-form" onSubmit={submit}>
    <h2>{initial ? 'Edit test profile' : 'New test profile'}</h2>
    <label>Profile name<input required maxLength="80" {...bind('name')}/></label>
    <div className="form-pair"><label>HTTP method<input readOnly {...bind('method')}/></label>
      <label>Approved endpoint<select {...bind('path')}><option>{target.requestPath}</option>
        {app.target === 'SAMPLE' && <option>/demo/orders/unsafe</option>}</select></label></div>
    {form.path.endsWith('/unsafe') && <p className="warning">Unsafe reference mode can create duplicate demo orders.</p>}
    {form.method === 'POST' && <label>Request JSON<textarea required maxLength="4096" rows="5" spellCheck="false" {...bind('requestJson')}/></label>}
    <div className="form-pair"><label>Idempotency header<select {...bind('keyHeader')} disabled={app.target === 'SAMPLE'}>
      <option value="">Omit header</option><option>Idempotency-Key</option><option>X-Idempotency-Key</option></select></label>
      <label>X-Test-Label<input maxLength="80" pattern="[A-Za-z0-9 ._\-]*" {...bind('testLabel')}/></label></div>
    {error && <ErrorNotice error={error}/>}
    <div className="actions"><button className="button primary" disabled={action.busy}>Save profile</button>
      <button className="button secondary" type="button" onClick={onCancel}>Cancel</button></div>
  </form>;
}

const scenarioChoices = app => Object.keys(scenarios).filter(item => app.target === 'SAMPLE' || item !== 'SLOW');

function IntegrationConfig({ app, appRequest }) {
  const root = `/integrations/${app.id}`;
  const profiles = useApi(root + '/profiles');
  const targets = useApi('/integration-targets');
  const action = useAction();
  const navigate = useNavigate();
  const [editor, setEditor] = useState(null);
  const [checkedStatus, setCheckedStatus] = useState(null);
  const [editApp, setEditApp] = useState(false);
  const [remove, setRemove] = useState(null);
  const [selected, setSelected] = useState('');
  const [scenario, setScenario] = useState('RETRY');
  const target = targets.data?.find(item => item.id === app.target && item.baseUrl === app.baseUrl);
  const picked = profiles.data?.find(profile => profile.id === selected) ?? profiles.data?.[0];
  function executeRun() {
    action.execute(async () => {
      const run = await api(`${root}/profiles/${picked.id}/runs`, { method: 'POST', body: { scenario } });
      navigate(`/connected-runs/${run.id}`);
    });
  }
  return <>
    <Link to="/integrations" className="text-link back-link">‹ Integration Hub</Link>
    <Heading title={app.name} description={app.description || targetName[app.target]}>
      <div className="actions"><Badge value={checkedStatus ?? app.connection}/>
        <button className="button primary" disabled={action.busy} onClick={() => action.execute(async () => {
          const result = await api(root + '/connection', { method: 'POST' });
          setCheckedStatus(result.connection);
          if (result.connection !== 'CONNECTED') throw new Error(`Connection status · ${connection[result.connection]}`);
        }, 'Connection verified')}>Test connection</button></div>
    </Heading>
    <section className="panel inset app-summary">
      <div><span className="muted">{targetName[app.target]}</span><code>{app.baseUrl}</code></div>
      <div className="actions"><Link className="text-link" to={`/history?source=connected&integration=${app.id}`}>View experiments <ArrowUpRight size={16}/></Link>
        <button className="button secondary" onClick={() => setEditApp(!editApp)}>Edit application</button>
        <button className="button secondary" onClick={() => setRemove({ name: app.name, path: root })}>Remove application</button></div>
    </section>
    <Feedback action={action}/>
    {editApp && <Load request={targets}>{data => <RegistrationForm initial={app} targets={data} action={action} onCancel={() => setEditApp(false)}
      onSave={input => action.execute(async () => {
        await api(root, { method: 'PUT', body: input });
        setEditApp(false);
        appRequest.reload();
      }, 'Application saved')}/>}</Load>}
    {remove && <section className="panel inset" role="group" aria-label="Confirm removal">
      <h2>Remove {remove.name}?</h2><p>Previous experiment evidence remains in history.</p>
      <div className="actions"><button className="button secondary" onClick={() => setRemove(null)}>Cancel removal</button>
        <button className="button danger" disabled={action.busy} onClick={() => action.execute(async () => {
          await api(remove.path, { method: 'DELETE' });
          if (remove.path === root) navigate('/integrations');
          else profiles.reload();
          setRemove(null);
        }, 'Profile removed')}>Confirm removal</button></div>
    </section>}
    <div className="split">
      <section className="panel inset"><div className="section-heading"><h2>Saved test profiles</h2>
        <button className="button secondary" disabled={!target} onClick={() => setEditor({})}><Plus size={16}/>Add profile</button></div>
        <Load request={profiles}>{items => items.length ? <ul className="profile-list">{items.map(profile =>
          <li key={profile.id}><div><strong>{profile.name}</strong><code>{profile.method} {profile.path}</code></div>
            <div className="actions"><button className="button secondary" disabled={!target} onClick={() => setEditor({ profile })}>Edit<span className="sr-only"> {profile.name}</span></button>
              <button className="button ghost" onClick={() => setRemove({ name: profile.name, path: `${root}/profiles/${profile.id}` })}>Remove<span className="sr-only"> {profile.name}</span></button></div></li>)}</ul>
          : <Empty title="No saved profiles" text="Save an approved endpoint and request body to run an experiment."/>}</Load>
      </section>
      <form className="panel inset config-form" onSubmit={event => { event.preventDefault(); executeRun(); }}>
        <h2>Run connected test</h2>
        <label>Test profile<select disabled={!picked} value={picked?.id ?? ''} onChange={event => setSelected(event.target.value)}>
          {!picked && <option value="">No saved profiles</option>}{profiles.data?.map(item => <option key={item.id} value={item.id}>{item.name}</option>)}
        </select></label>
        <label>Failure scenario<select value={scenario} onChange={event => setScenario(event.target.value)}>
          {scenarioChoices(app).map(item => <option key={item} value={item}>{scenarios[item][0]}</option>)}
        </select></label>
        <button className="button primary" disabled={!picked || !target || action.busy}><Activity size={16}/>{action.busy ? 'Working…' : 'Run connected test'}</button>
      </form>
    </div>
    {editor && target && <ProfileEditor key={editor.profile?.id ?? 'new'} app={app} target={target} initial={editor.profile}
      onCancel={() => setEditor(null)} action={action} onSave={input => action.execute(async () => {
        await api(root + '/profiles' + (editor.profile ? '/' + editor.profile.id : ''),
          { method: editor.profile ? 'PUT' : 'POST', body: input });
        setEditor(null);
        profiles.reload();
      }, 'Profile saved')}/>}
  </>;
}

export function IntegrationDetails() {
  const { id } = useParams();
  const request = useApi(`/integrations/${id}`);
  return <Load request={request}>{app => <IntegrationConfig key={app.id} app={app} appRequest={request}/>}</Load>;
}

export function ConnectedEvidence({ run, compact = false }) {
  const records = run.verifiedRecords;
  const evidence = run.evidence;
  return <div className="connected-evidence">
    <div className="actions"><Badge value={run.mode}/><Badge value={run.execution}/><Badge value={run.verification}/></div>
    <dl className="facts">
      <div><dt>Request attempts</dt><dd>{run.attempts}</dd></div>
      <div><dt>Duration</dt><dd>{run.durationMs} ms</dd></div>
      <div><dt>Expected records</dt><dd>{run.expectedRecords ?? '—'}</dd></div>
      <div><dt>Observed records</dt><dd>{records ?? 'Unknown'}</dd></div>
    </dl>
    <p>{evidence.explanation}</p>
    {records !== null && <p className="record-ids"><Database size={17}/> Record IDs <code>{evidence.verifiedOrderIds.join(', ') || 'None'}</code></p>}
    <ol className="attempts">{evidence.requests.map(item => <li key={item.number}><span>Attempt {item.number}</span>
      <code>{item.status == null ? 'No HTTP response' : `HTTP ${item.status}`}</code><span>{item.durationMs} ms</span>
      {item.outcome === 'RESPONSE_LOST' && <small>Response loss simulated</small>}
      {item.orderId != null && <small>Receipt #{item.orderId}</small>}
      {item.error && <small className="warning">{item.error}</small>}</li>)}</ol>
    {!compact && <div className="config-form">
      <p>Retry key <code>{evidence.retryKey ?? 'No header configured'}</code></p>
      <p>Response bodies {evidence.sameResponse === null ? 'could not be compared' : evidence.sameResponse ? 'matched byte for byte' : 'differed'}</p>
      <div className="digest-list">{evidence.requests.filter(item => item.digest).map(item =>
        <p key={item.number}>Attempt {item.number} · {item.responseBytes} bytes · SHA-256 <code>{item.digest}</code></p>)}</div>
    </div>}
    {compact && <Link className="text-link" to={`/connected-runs/${run.id}`}>Inspect evidence <ArrowUpRight size={16}/></Link>}
  </div>;
}

function ConnectedEvents({ id }) {
  const timeline = useApi(`/connected-runs/${id}/timeline`);
  return <Load request={timeline}>{events => <ol className="events">{events.map(event =>
    <li key={event.sequence}><span className={`event-icon ${event.type.toLowerCase()}`}><Activity size={16}/></span>
      <div><div className="event-title"><strong>{event.type.replaceAll('_', ' ')}</strong>{event.status && <code>HTTP {event.status}</code>}</div>
        <p>{event.message}</p><small>{event.attempt ? `Attempt ${event.attempt}` : 'Experiment'} · <time dateTime={event.at}>{eventTime.format(new Date(event.at))}</time>
          {event.orderId != null && ` · Receipt #${event.orderId}`}</small></div><span className="mono elapsed">+{event.elapsedMs} ms</span></li>)}</ol>}</Load>;
}

export function ConnectedDetails() {
  const { id } = useParams();
  const request = useApi(`/connected-runs/${id}`);
  return <>
    <Link className="text-link back-link" to="/history?source=connected">‹ Connected history</Link>
    <Load request={request}>{run => <>
      <Heading title={scenarios[run.scenario][0]} description={`${run.integrationName} · ${run.profileName} · ${dateTime(run.createdAt)}`}>
        <Link className="button secondary" to={`/timeline?source=connected&integration=${run.integrationId}&run=${id}`}>Open request timeline</Link>
      </Heading>
      <section className="panel inset"><h2>Execution and verification</h2><p className="mono break-word">{run.id}</p><ConnectedEvidence run={run}/></section>
      <section className="panel inset"><h2>Request timeline</h2>{run.evidence.timelineAvailable ? <ConnectedEvents id={id}/> :
        <Empty title="Timeline unavailable" text="MySQL recorded the result and attempt evidence. The MongoDB trace write failed."/>}</section>
    </>}</Load>
  </>;
}

export function ConnectedTable({ rows }) {
  if (!rows.length) return <Empty title="No connected runs" text="Choose a test profile in the Integration Hub to start collecting evidence."><Link className="text-link" to="/integrations">Open Integration Hub <ArrowRight size={16}/></Link></Empty>;
  return <div className="table-scroll"><table><thead><tr><th>Application and scenario</th><th>Execution</th><th>Verification</th><th>Records</th><th>Started</th></tr></thead>
    <tbody>{rows.map(run => <tr key={run.id}><td><Link to={`/connected-runs/${run.id}`}><strong>{scenarios[run.scenario][0]}</strong><small className="table-secondary">{run.integrationName} · {run.profileName}</small></Link></td>
      <td><Badge value={run.execution}/></td><td><Badge value={run.verification}/></td><td>{run.verifiedRecords ?? 'Unknown'}</td><td>{dateTime(run.createdAt)}</td></tr>)}</tbody></table></div>;
}

export function SourcePicker({ connected, onChange }) {
  return <div className="source-picker" role="group" aria-label="Experiment source">
    <button aria-pressed={!connected} onClick={() => onChange(false)}>Built-in demo</button>
    <button aria-pressed={connected} onClick={() => onChange(true)}>Connected application</button>
  </div>;
}

export function ConnectedBrowser({ timeline = false }) {
  const [search, setSearch] = useSearchParams();
  const group = search.get('integration') ?? '';
  const run = search.get('run');
  const offset = Math.max(0, Math.min(100000, parseInt(search.get('offset') ?? '0', 10) || 0));
  const apps = useApi('/integrations');
  const runs = useApi(`/connected-runs?limit=25&offset=${offset}${group ? `&integration=${encodeURIComponent(group)}` : ''}`);
  function filter(key, value, clear = []) {
    const next = new URLSearchParams(search);
    clear.forEach(item => next.delete(item));
    if (value) next.set(key, value);
    else next.delete(key);
    setSearch(next);
  }
  return <section className="panel">
    <div className="section-heading inset"><h2>{timeline ? 'Connected request trace' : 'Connected experiments'}</h2>
      <Load request={apps}>{data => <label className="filter">Application<select value={group} onChange={event => filter('integration', event.target.value, ['offset', 'run'])}>
        <option value="">All applications</option>
        {group && !data.some(app => app.id === group) && <option value={group}>Archived application</option>}
        {data.map(app => <option key={app.id} value={app.id}>{app.name}</option>)}</select></label>}</Load>
    </div>
    <Load request={runs}>{items => {
      const id = run ?? items[0]?.id;
      return <>
        {!timeline || !id ? <ConnectedTable rows={items}/> : <div className="inset">
          <label className="filter">Experiment<select value={id} onChange={event => filter('run', event.target.value)}>
            {!items.some(item => item.id === id) && <option value={id}>Selected experiment</option>}
            {items.map(item => <option key={item.id} value={item.id}>{item.integrationName} · {scenarios[item.scenario][0]} · {item.id.slice(0, 8)}</option>)}
          </select></label>
          <ConnectedEvents key={id} id={id}/>
          <Link className="text-link" to={`/connected-runs/${id}`}>Experiment details <ArrowUpRight size={16}/></Link>
        </div>}
        {(offset > 0 || items.length === 25) && <div className="actions inset">
          <button className="button secondary" disabled={offset === 0} onClick={() => filter('offset', offset - 25, ['run'])}>Previous</button>
          <button className="button secondary" disabled={items.length !== 25} onClick={() => filter('offset', offset + 25, ['run'])}>Next</button>
        </div>}
      </>;
    }}</Load>
  </section>;
}

function CompareProfiles({ app }) {
  const profiles = useApi(`/integrations/${app.id}/profiles`);
  const [first, setFirst] = useState('');
  const [second, setSecond] = useState('');
  const [scenario, setScenario] = useState('RETRY');
  const [results, setResults] = useState(null);
  const action = useAction();
  return <Load request={profiles}>{items => {
    if (items.length < 2) return <Empty title="Two saved profiles required" text="Configure both explicitly approved profiles before comparing."/>;
    const a = first || (app.target === 'SAMPLE' && items.find(item => item.path.endsWith('/unsafe'))?.id) || items[0].id;
    const b = second || (app.target === 'SAMPLE' && items.find(item => item.path.endsWith('/protected'))?.id) || items[1].id;
    return <>
      <form className="config-form" onSubmit={event => {
        event.preventDefault();
        setResults(null);
        action.execute(async () => {
          const attempt = profile => api(`/integrations/${app.id}/profiles/${profile}/runs`, { method: 'POST', body: { scenario } });
          const entries = await Promise.allSettled([attempt(a), attempt(b)]);
          setResults(entries);
        });
      }}>
        <div className="form-pair">{[[a, setFirst, 'First profile'], [b, setSecond, 'Second profile']].map(([value, set, label]) =>
          <label key={label}>{label}<select value={value} onChange={event => set(event.target.value)}>
            {items.map(item => <option key={item.id} value={item.id}>{item.name}</option>)}
          </select></label>)}</div>
        <label>Scenario<select value={scenario} onChange={event => setScenario(event.target.value)}>
          {scenarioChoices(app).map(item => <option key={item} value={item}>{scenarios[item][0]}</option>)}
        </select></label>
        <div className="actions"><button className="button primary" disabled={a === b || action.busy}><GitCompareArrows size={17}/>{action.busy ? 'Running both profiles…' : 'Run connected comparison'}</button>
          {a === b && <p>Choose two distinct profiles.</p>}</div>
      </form>
      <Feedback action={action}/>
      {results && <div className="comparison connected-comparison">{results.map((result, index) => <section className="panel inset" key={index}>
        <h2>{result.status === 'fulfilled' ? result.value.profileName : `Profile ${index + 1}`}</h2>
        {result.status === 'fulfilled' ? <ConnectedEvidence run={result.value} compact/> : <ErrorNotice error={result.reason}/>}</section>)}</div>}
    </>;
  }}</Load>;
}

export function ConnectedComparison() {
  const apps = useApi('/integrations');
  const [selected, setSelected] = useState('');
  return <section className="panel inset config-form"><Load request={apps}>{data => {
    const app = data.find(item => item.id === selected) ?? data[0];
    if (!app) return <Empty title="Connect an application first" text="The reference application includes the two profiles for this comparison."><Link className="button primary" to="/integrations">Open Integration Hub</Link></Empty>;
    return <>
      <label>Application<select value={app.id} onChange={event => setSelected(event.target.value)}>
        {data.map(item => <option value={item.id} key={item.id}>{item.name}</option>)}</select></label>
      <CompareProfiles key={app.id} app={app}/>
    </>;
  }}</Load></section>;
}

export function ConnectedDashboard() {
  const apps = useApi('/integrations');
  const overview = useApi('/connected-overview');
  const recent = useApi('/connected-runs?limit=5');
  return <>
    <section className="panel inset"><div className="section-heading"><h2>Connected applications</h2><Link className="text-link" to="/integrations">Integration Hub <ArrowUpRight size={16}/></Link></div>
      <Load request={apps}>{items => <dl className="facts app-metrics">
        {[[items.length, 'Registered'], ...['CONNECTED', 'UNREACHABLE', 'MISCONFIGURED', 'UNCHECKED']
          .map(status => [items.filter(app => app.connection === status).length, connection[status]])].map(([value, label]) =>
          <div key={label}><dt>{label}</dt><dd>{value}</dd></div>)}</dl>}</Load>
      <Load request={overview}>{data => <>
        <dl className="facts app-metrics">{[['total', 'Connected runs'], ['passed', 'Passed'], ['failed', 'Failed'], ['verified', 'Verified'],
          ['unverified', 'Unverified'], ['inconclusive', 'Inconclusive'], ['duplicates', 'Duplicates detected'], ['prevented', 'Duplicates prevented']]
          .map(([key, label]) => <div key={key}><dt>{label}</dt><dd>{data.connected[key]}</dd></div>)}</dl>
        <h3>Scenario breakdown</h3>
        {data.scenarios.length ? <div className="scenario-bars">{data.scenarios.map(item => {
          const max = Math.max(...data.scenarios.map(row => row.demo + row.connected));
          return <div key={item.scenario}><span>{scenarios[item.scenario][0]}</span><div className="scenario-bar" aria-label={`${item.demo} built-in, ${item.connected} connected`}>
            <i style={{ width: `${100 * item.demo / max}%` }}/><i style={{ width: `${100 * item.connected / max}%` }}/></div>
            <small>{item.demo} built-in · {item.connected} connected</small></div>;
        })}</div> : <p>Run an experiment to populate the breakdown.</p>}
      </>}</Load>
    </section>
    <section className="panel"><div className="section-heading inset"><h2>Latest connected runs</h2><Link className="text-link" to="/history?source=connected">View history <ArrowUpRight size={16}/></Link></div>
      <Load request={recent}>{rows => <ConnectedTable rows={rows}/>}</Load></section>
  </>;
}
