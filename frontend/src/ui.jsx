import { ArrowUpRight, CircleAlert, FlaskConical, LoaderCircle } from 'lucide-react';
import { Link } from 'react-router-dom';

export const scenarios = {
  NORMAL: ['Normal success', 'Commit an order and return a receipt.'],
  SLOW: ['Slow response', 'Hold the response for 1.2 seconds after commit.'],
  RESPONSE_LOST: ['Response lost', 'Commit the order, then simulate a client timeout.'],
  DUPLICATE: ['Duplicate submission', 'Submit the same cart concurrently.'],
  RETRY: ['Retry after failure', 'Lose the first response and retry the same request.'],
};

export const dateTime = value => new Date(value).toLocaleString(undefined, {
  dateStyle: 'medium', timeStyle: 'short',
});
export const money = cents => new Intl.NumberFormat('en', { style: 'currency', currency: 'USD' }).format(cents / 100);

export function Heading({ title, description, children }) {
  return <header className="heading"><div><h1>{title}</h1><p>{description}</p></div>{children}</header>;
}

export function Load({ request, children }) {
  if (request.loading) return <p className="notice" role="status"><LoaderCircle className="spin" size={18}/> Loading workspace…</p>;
  if (request.error) return <ErrorNotice error={request.error}><button className="button secondary" onClick={request.reload}>Try again</button></ErrorNotice>;
  return children(request.data);
}

export function ErrorNotice({ error, children }) {
  return <div className="notice error" role="alert"><CircleAlert size={19}/><span>{error.message}</span>{children}</div>;
}

export function Empty({ title, text, children }) {
  return <div className="empty"><FlaskConical size={23}/><strong>{title}</strong><p>{text}</p>{children}</div>;
}

export function Badge({ value }) {
  return <span className={`badge ${value.toLowerCase()}`}>{value.toLowerCase()}</span>;
}

export function HistoryTable({ rows, emptyAction = true }) {
  if (!rows.length) return <Empty title="No experiments yet" text="Run a scenario to collect request events and order records.">
    {emptyAction && <Link className="button secondary" to="/lab">Open simulation lab <ArrowUpRight size={15}/></Link>}
  </Empty>;
  return <div className="table-scroll"><table><thead><tr><th>Scenario</th><th>Mode</th><th>Result</th><th>Orders</th><th>Started</th><th><span className="sr-only">Details</span></th></tr></thead>
    <tbody>{rows.map(run => <tr key={run.id}><td><Link to={`/history/${run.id}`}>{scenarios[run.scenario][0]}</Link></td><td><Badge value={run.mode}/></td><td><Badge value={run.state}/></td><td className="mono">{run.recordedOrders}</td><td>{dateTime(run.createdAt)}</td><td><Link aria-label={`Details for ${scenarios[run.scenario][0]}`} to={`/history/${run.id}`}><ArrowUpRight size={16}/></Link></td></tr>)}</tbody>
  </table></div>;
}
