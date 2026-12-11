import { Card, Typography } from 'antd';
import type { ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { Can } from '../../../../shared/auth/Can';

/** One dashboard card with its title as a heading. */
export function DashboardCard({ title, children }: { title: string; children: ReactNode }) {
  return (
    <Card
      title={
        <Typography.Title level={3} style={{ margin: 0, fontSize: 16 }}>
          {title}
        </Typography.Title>
      }
      style={{ height: '100%' }}
    >
      {children}
    </Card>
  );
}

interface StatProps {
  label: string;
  value: number;
  /** The page the count opens, shown as a link only to members who hold `perm`. */
  to?: string;
  perm?: string;
}

/** A labelled count; with `to` the count links to its page. */
export function Stat({ label, value, to, perm }: StatProps) {
  const text = value.toLocaleString();
  const link = to ? (
    <Link to={to} aria-label={`${label}: ${text}`}>
      {text}
    </Link>
  ) : null;
  return (
    <div style={{ display: 'flex', justifyContent: 'space-between', gap: 16 }}>
      <dt>{label}</dt>
      <dd style={{ margin: 0, fontWeight: 600 }}>
        {link && perm ? (
          <Can perm={perm} fallback={text}>
            {link}
          </Can>
        ) : (
          (link ?? text)
        )}
      </dd>
    </div>
  );
}

/** A list of `Stat`s. */
export function StatList({ children }: { children: ReactNode }) {
  return <dl style={{ margin: 0, display: 'grid', gap: 8 }}>{children}</dl>;
}
