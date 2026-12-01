import { useState } from 'react';
import { Link, useParams, useSearchParams } from 'react-router-dom';
import { Activity, ArrowLeft, ArrowRight, ArrowUpRight, Check, CircleAlert, Clock3, Copy,
  Database, FlaskConical, GitCompareArrows, Keyboard, Mouse, Plug, Play, ShieldCheck } from 'lucide-react';
import { api, useApi } from './api';
import { ConnectedBrowser, ConnectedComparison, ConnectedDashboard, SourcePicker } from './integrations';
import { Badge, dateTime, Empty, ErrorNotice, Heading, HistoryTable, Load, money, scenarios } from './ui';

const metrics = [
  ['Total experiments', 'total', FlaskConical, 'blue'],
  ['Successful', 'successful', Check, 'teal'],
  ['Failed', 'failed', CircleAlert, 'rose'],
  ['Duplicates detected', 'duplicates', Copy, 'amber'],
  ['Duplicates prevented', 'prevented', ShieldCheck, 'teal'],
];

export function Dashboard() {
  const stats = useApi('/dashboard');
  const history = useApi('/experiments');
  return <>
    <Heading title="Dashboard" description="Track experiment outcomes and verify how your orders recover.">
      <Link className="button primary" to="/lab"><Play size={16}/> New experiment</Link>
    </Heading>
    <Load request={stats}>{values => <><h2>Built-in demo</h2><div className="metrics">{metrics.map(([label, key, Icon, tone]) =>
      <div className="panel metric" key={key}><div className={`chip ${tone}`}><Icon size={18}/></div>
        <strong>{values[key].toLocaleString()}</strong><span>{label}</span></div>)}</div></>}</Load>
    <div className="dashboard-grid">
      <section className="panel inset"><div className="section-heading"><div><h2>Experiment outcomes</h2><p>Recorded results across this workspace</p></div><Activity size={18}/></div>
        <Load request={stats}>{values => <div className="outcomes">{[['Successful', 'successful', 'teal'], ['Failed', 'failed', 'rose']].map(([name, key, tone]) =>
          <div className="bar-group" key={key}><div><span>{name}</span><strong>{values[key]}</strong></div>
            <div className="bar" role="meter" aria-label={name} aria-valuemin={0} aria-valuemax={Math.max(1, values.total)} aria-valuenow={values[key]}>
              <i className={tone} style={{ width: `${values.total ? 100 * values[key] / values.total : 0}%` }}/></div></div>)}</div>}</Load>
      </section>
      <section className="panel inset highlight"><div className="chip blue"><GitCompareArrows size={18}/></div><h2>What changes with a retry?</h2>
        <p>Run the same post-commit failure with and without idempotency. Compare the actual orders saved in MySQL.</p>
        <Link to="/comparison" className="text-link">Compare recovery <ArrowRight size={16}/></Link>
      </section>
    </div>
    <section className="panel"><div className="section-heading inset"><div><h2>Recent experiments</h2><p>Latest runs from this workspace</p></div><Link to="/history" className="text-link">View history <ArrowUpRight size={16}/></Link></div>
      <Load request={history}>{rows => <HistoryTable rows={rows.slice(0, 5)}/>}</Load></section>
    <ConnectedDashboard/>
  </>;
}

function CartFields({ products, cart, setCart, disabled, id }) {
  return <div className="fields">
    <label htmlFor={`${id}-product`}>Product<select disabled={disabled} id={`${id}-product`} value={cart.sku}
      onChange={event => setCart({ ...cart, sku: event.target.value })}>
      {products.map(product => <option key={product.sku} value={product.sku}>{product.name} · {money(product.priceCents)}</option>)}
    </select></label>
    <label htmlFor={`${id}-quantity`}>Quantity<input disabled={disabled} id={`${id}-quantity`} type="number" min="1" max="20" required
      value={cart.quantity} onChange={event => setCart({ ...cart, quantity: event.target.value })}/></label>
  </div>;
}

function validCart(cart) {
  return { ...cart, quantity: Number(cart.quantity) };
}

function RunResult({ run, showDetails = true }) {
  return <div className="run-result">
    <div className="section-heading"><h3>{scenarios[run.scenario][0]}</h3><Badge value={run.state}/></div>
    <dl className="facts"><div><dt>Committed orders</dt><dd>{run.recordedOrders}</dd></div>
      <div><dt>Attempts</dt><dd>{run.attempts}</dd></div><div><dt>Duplicates prevented</dt><dd>{run.prevented}</dd></div>
      <div><dt>Duration</dt><dd>{run.durationMs} ms</dd></div></dl>
    <div className="actions">{showDetails && <Link className="button secondary" to={`/history/${run.id}`}>Inspect results <ArrowUpRight size={16}/></Link>}
      <Link className="text-link" to={`/timeline?run=${run.id}`}>Request timeline <ArrowRight size={16}/></Link></div>
  </div>;
}

export function Lab() {
  const products = useApi('/products');
  const [cart, setCart] = useState({ sku: 'SIGNAL', quantity: 1 });
  const [scenario, setScenario] = useState('RETRY');
  const [mode, setMode] = useState('PROTECTED');
  const [result, setResult] = useState({});
  async function run(event) {
    event.preventDefault();
    setResult({ loading: true });
    try {
      const data = await api('/experiments', { method: 'POST', body: { ...validCart(cart), scenario, mode } });
      setResult({ data });
    } catch (error) {
      setResult({ error });
    }
  }
  return <>
    <Heading title="Simulation Lab" description="Choose a failure scenario, then inspect the requests and committed orders."/>
    <div className="split">
      <form className="panel inset" onSubmit={run}>
        <fieldset disabled={result.loading}><legend>Failure scenario</legend><div className="options">
          {Object.entries(scenarios).map(([key, [label, description]]) => <label className="choice" key={key}>
            <input type="radio" name="scenario" value={key} checked={scenario === key} onChange={() => setScenario(key)}/>
            <span><strong>{label}</strong><small>{description}</small></span>
          </label>)}</div>
        </fieldset>
        <fieldset disabled={result.loading}><legend>Processing mode</legend><div className="segmented">
          <label><input type="radio" name="mode" checked={mode === 'PROTECTED'} onChange={() => setMode('PROTECTED')}/> Protected</label>
          <label><input type="radio" name="mode" checked={mode === 'UNSAFE'} onChange={() => setMode('UNSAFE')}/> Unsafe demo</label>
        </div></fieldset>
        {mode === 'UNSAFE' && <p className="warning"><CircleAlert size={17}/> This isolated run can create duplicate sample orders.</p>}
        <Load request={products}>{data => <CartFields products={data} cart={cart} setCart={setCart} disabled={result.loading} id="lab"/>}</Load>
        <button className="button primary" disabled={result.loading || !products.data}><Play size={16}/>{result.loading ? 'Running experiment…' : 'Run experiment'}</button>
      </form>
      <section className="panel inset side-panel"><div className="section-heading"><h2>Run result</h2><Activity size={19}/></div>
        {result.loading && <div className="empty" role="status"><Activity className="pulse" size={24}/><strong>Running scenario…</strong><p>Waiting for the backend to finish.</p></div>}
        {result.error && <ErrorNotice error={result.error}/>}
        {result.data && <RunResult run={result.data}/>}
        {!result.loading && !result.data && !result.error && <Empty title="Ready for a run" text="Your order count and links to the stored evidence will appear here."/>}
      </section>
    </div>
  </>;
}

const productIcons = { SIGNAL: Keyboard, ORBIT: Mouse, RELAY: Plug };

export function Checkout() {
  const products = useApi('/products');
  const [cart, setCart] = useState({ sku: 'SIGNAL', quantity: 1 });
  const [timeout, setTimeoutEnabled] = useState(false);
  const [pending, setPending] = useState(null);
  const [result, setResult] = useState({});
  const product = products.data?.find(item => item.sku === cart.sku);

  async function place(event) {
    event.preventDefault();
    const submission = pending ?? { key: crypto.randomUUID(), cart: validCart(cart), timeout };
    setPending(submission);
    setResult({ loading: true });
    try {
      const receipt = await api(`/orders?simulateTimeout=${submission.timeout}`,
        { method: 'POST', key: submission.key, body: submission.cart });
      setResult({ data: receipt });
      setPending(null);
    } catch (error) {
      setResult({ error });
    }
  }
  return <>
    <Heading title="Sample Checkout" description="Place a simulated order and test what happens when you retry it."/>
    <Load request={products}>{data => <form className="split" onSubmit={place}>
      <section className="panel inset"><h2>Choose a product</h2><fieldset disabled={!!pending}><legend className="sr-only">Sample products</legend>
        <div className="options product-options">{data.map(item => {
          const Icon = productIcons[item.sku] ?? Plug;
          return <label className="choice" key={item.sku}><input type="radio" name="product" checked={cart.sku === item.sku}
            onChange={() => setCart({ ...cart, sku: item.sku })}/><Icon size={22}/>
            <span><strong>{item.name}</strong><small>{item.description}</small></span><b>{money(item.priceCents)}</b></label>;
        })}</div>
      </fieldset></section>
      <section className="panel inset side-panel"><h2>Order summary</h2>
        <label className="quantity">Quantity<input type="number" min="1" max="20" required disabled={!!pending}
          value={cart.quantity} onChange={event => setCart({ ...cart, quantity: event.target.value })}/></label>
        <label className="check"><input type="checkbox" checked={timeout} disabled={!!pending}
          onChange={event => setTimeoutEnabled(event.target.checked)}/> Simulate a timeout after commit</label>
        <div className="total"><span>Simulated total</span><strong>{money((product?.priceCents ?? 0) * cart.quantity)}</strong></div>
        {pending && <p className="request-key">Idempotency key <code>{pending.key}</code></p>}
        {result.error && <ErrorNotice error={result.error}/>}
        {result.data && <p className="notice success" role="status"><Check size={18}/> {result.data.replayed ? 'Recovered original order' : 'Created order'} #{result.data.id}</p>}
        <div className="actions"><button className="button primary" disabled={result.loading}>{result.loading ? 'Submitting…' : pending ? 'Retry same request' : 'Place simulated order'}</button>
          {pending && !result.loading && <button type="button" className="button secondary" onClick={() => { setPending(null); setResult({}); }}>Clear attempt</button>}
        </div>
      </section>
    </form>}</Load>
  </>;
}

export function Comparison() {
  const [connected, setConnected] = useState(false);
  return <>
    <SourcePicker connected={connected} onChange={setConnected}/>
    {connected ? <><Heading title="Recovery Comparison" description="Compare two explicitly configured profiles and inspect real target evidence."/><ConnectedComparison/></> : <BuiltInComparison/>}
  </>;
}

function BuiltInComparison() {
  const [results, setResults] = useState({});
  async function compare() {
    setResults({ loading: true });
    const entries = await Promise.allSettled(['UNSAFE', 'PROTECTED'].map(mode => api('/experiments', {
      method: 'POST', body: { sku: 'SIGNAL', quantity: 1, scenario: 'RETRY', mode },
    })));
    setResults({ entries });
  }
  return <>
    <Heading title="Recovery Comparison" description="Run the same post-commit timeout and retry against both processing modes.">
      <button className="button primary" onClick={compare} disabled={results.loading}><GitCompareArrows size={17}/>{results.loading ? 'Running both modes…' : 'Run comparison'}</button>
    </Heading>
    <div className="comparison">{[
      ['UNSAFE', 'Before the fix', 'The isolated unsafe path creates a new order on each attempt.', 'amber'],
      ['PROTECTED', 'After the fix', 'The retry uses the same key and returns the first committed order.', 'teal'],
    ].map(([mode, title, text, tone], index) => {
      const entry = results.entries?.[index];
      return <section className="panel inset" key={mode}><div className="section-heading"><div className={`chip ${tone}`}>{index ? <ShieldCheck size={19}/> : <CircleAlert size={19}/>}</div><Badge value={mode}/></div>
        <h2>{title}</h2><p>{text}</p>
        {entry?.status === 'fulfilled' ? <RunResult run={entry.value}/> : entry ? <ErrorNotice error={entry.reason}/> :
          <p className="comparison-placeholder" role={results.loading ? 'status' : undefined}>{results.loading ? 'Waiting for this run…' : 'Run the comparison to see committed orders.'}</p>}
      </section>;
    })}</div>
  </>;
}

function SourcePage({ title, description, timeline = false, children }) {
  const [search, setSearch] = useSearchParams();
  const connected = search.get('source') === 'connected';
  return <>
    <Heading title={title} description={description}/>
    <SourcePicker connected={connected} onChange={value => setSearch(value ? { source: 'connected' } : {})}/>
    {connected ? <ConnectedBrowser timeline={timeline}/> : children}
  </>;
}

export function HistoryPage() {
  return <SourcePage title="Experiment History" description="Filter saved built-in and connected experiments and inspect their evidence."><BuiltInHistory/></SourcePage>;
}

function BuiltInHistory() {
  const history = useApi('/experiments');
  const [mode, setMode] = useState('ALL');
  return <>
    <section className="panel"><div className="section-heading inset"><h2>Saved experiments</h2>
      <label className="filter">Mode<select value={mode} onChange={event => setMode(event.target.value)}><option value="ALL">All modes</option><option value="PROTECTED">Protected</option><option value="UNSAFE">Unsafe</option></select></label></div>
      <Load request={history}>{rows => {
        const matches = mode === 'ALL' ? rows : rows.filter(run => run.mode === mode);
        return rows.length && !matches.length ? <Empty title="No matching experiments" text="Choose another processing mode."/> : <HistoryTable rows={matches}/>;
      }}</Load>
    </section>
  </>;
}

const eventIcons = { COMMITTED: Database, REPLAYED: ShieldCheck, DELAY: Clock3, ERROR: CircleAlert, RESPONSE_LOST: CircleAlert, OUTCOME: Check };

function EventList({ id }) {
  const trace = useApi(`/experiments/${id}/timeline`);
  return <Load request={trace}>{events => <ol className="events">{events.map(event => {
    const Icon = eventIcons[event.type] ?? Activity;
    return <li key={event.sequence}><span className={`event-icon ${event.type.toLowerCase()}`}><Icon size={16}/></span><div>
      <div className="event-title"><strong>{event.message}</strong>{event.status && <code className={event.status >= 400 ? 'timeout' : ''}>HTTP {event.status}</code>}</div>
      <small>{event.attempt ? `Attempt ${event.attempt}` : 'Experiment'}{event.orderId ? ` · Order #${event.orderId}` : ''} · {new Date(event.at).toLocaleTimeString()}</small></div>
      <span className="mono elapsed">+{event.elapsedMs} ms</span></li>;
  })}</ol>}</Load>;
}

export function Timeline() {
  return <SourcePage title="Request Timeline" description="Follow requests from the first attempt to their final outcome." timeline><BuiltInTimeline/></SourcePage>;
}

function BuiltInTimeline() {
  const requests = useApi('/requests');
  const [search, setSearch] = useSearchParams();
  const selected = search.get('run');
  return <>
    <Load request={requests}>{items => {
      if (!items.length && !selected) return <section className="panel"><Empty title="No timelines yet" text="Run an experiment to record request events."><Link className="button secondary" to="/lab">Open simulation lab</Link></Empty></section>;
      const id = selected ?? items[0].experimentId;
      return <section className="panel inset"><div className="section-heading"><h2>Request events</h2>
        <label className="filter">Experiment<select value={id} onChange={event => setSearch({ run: event.target.value })}>
          {!items.some(item => item.experimentId === id) && <option value={id}>Selected experiment</option>}
          {items.map(item => <option key={item.experimentId} value={item.experimentId}>{item.experimentId.slice(0, 8)} · {dateTime(item.createdAt)} · {item.eventCount} events</option>)}
        </select></label></div>
        <EventList key={id} id={id}/>
        <Link className="text-link" to={`/history/${id}`}>Experiment details <ArrowUpRight size={16}/></Link>
      </section>;
    }}</Load>
  </>;
}

export function Details() {
  const { id } = useParams();
  const detail = useApi(`/experiments/${id}`);
  return <>
    <Link className="text-link back-link" to="/history"><ArrowLeft size={16}/> Experiment history</Link>
    <Load request={detail}>{({ result, orders }) => <>
      <Heading title={scenarios[result.scenario][0]} description={`Experiment ${result.id} · ${dateTime(result.createdAt)}`}><Badge value={result.mode}/></Heading>
      <section className="panel inset"><h2>Run summary</h2><RunResult run={result} showDetails={false}/></section>
      <section className="panel"><div className="section-heading inset"><div><h2>Committed orders</h2><p>Order records read from MySQL</p></div><Database size={19}/></div>
        {!orders.length ? <Empty title="No committed orders" text="MySQL has no order records for this run."/> :
          <div className="table-scroll"><table><thead><tr><th>Order ID</th><th>Product SKU</th><th>Quantity</th><th>Total</th></tr></thead>
            <tbody>{orders.map(order => <tr key={order.id}><td className="mono">#{order.id}</td><td>{order.sku}</td><td>{order.quantity}</td><td>{money(order.totalCents)}</td></tr>)}</tbody></table></div>}
      </section>
      <section className="panel inset"><h2>Request events</h2><EventList key={id} id={id}/></section>
    </>}</Load>
  </>;
}
