import { Alert, Button, Card, Col, Empty, Pagination, Row, Segmented, Space, Spin, Tag, Typography } from 'antd';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { ConfirmDialog } from '../../components/ConfirmDialog';
import { useDeleteSetup, useSetups, useUpdateSetup } from '../api';
import { toUpdateRequest } from '../schemas';
import type { ActiveFilter, Setup } from '../types';

const PAGE_SIZE = 24;

const FILTERS: { value: ActiveFilter; label: string }[] = [
  { value: 'true', label: 'Active' },
  { value: 'false', label: 'Retired' },
  { value: 'all', label: 'All' },
];

function problem(error: unknown): string {
  return error instanceof ApiError ? error.message : errorMessage(undefined);
}

const plural = (count: number, word: string) => `${count} ${word}${count === 1 ? '' : 's'}`;

/**
 * JRN-04: `/journal/setups`, the member's playbook as cards (name, timeframes, rule count, active or retired) with
 * retire, reactivate and delete. A Setup used by a Trade cannot be deleted; retiring keeps it on its Trades and out of
 * the pickers.
 */
export function SetupsPage() {
  usePageTitle('Setups');
  const navigate = useNavigate();
  const [active, setActive] = useState<ActiveFilter>('true');
  const [page, setPage] = useState(0);
  const { data, isPending, isFetching, isError, error } = useSetups(active, page, PAGE_SIZE);
  const retire = useUpdateSetup();
  const remove = useDeleteSetup();
  const [deleting, setDeleting] = useState<Setup | null>(null);

  function closeDelete() {
    remove.reset();
    setDeleting(null);
  }

  const items = data?.items ?? [];

  return (
    <>
      <Typography.Title level={2}>Setups</Typography.Title>
      <Space style={{ marginBottom: 16 }} wrap>
        <Button type="primary" onClick={() => void navigate('/journal/setups/new')}>
          New setup
        </Button>
        <Segmented<ActiveFilter>
          aria-label="Show setups"
          options={FILTERS}
          value={active}
          onChange={(value) => {
            setActive(value);
            setPage(0);
          }}
        />
      </Space>
      {(isError || retire.isError) && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={problem(isError ? error : retire.error)}
          style={{ marginBottom: 16 }}
        />
      )}
      <Spin spinning={isFetching}>
        {!isPending && items.length === 0 ? (
          <Empty description={active === 'true' ? 'No setups yet. Add your first setup.' : 'No setups here.'} />
        ) : (
          <Row gutter={[16, 16]} role="list" aria-label="Setups">
            {items.map((setup) => (
              <Col key={setup.id} xs={24} md={12} xl={8} role="listitem">
                <Card
                  title={
                    <Space>
                      <Link to={`/journal/setups/${setup.id}`}>{setup.name}</Link>
                      {setup.active ? <Tag color="green">Active</Tag> : <Tag>Retired</Tag>}
                    </Space>
                  }
                  actions={[
                    <Link key="edit" to={`/journal/setups/${setup.id}`} aria-label={`Edit ${setup.name}`}>
                      Edit
                    </Link>,
                    <Button
                      key="retire"
                      type="link"
                      size="small"
                      aria-label={`${setup.active ? 'Retire' : 'Reactivate'} ${setup.name}`}
                      loading={retire.isPending && retire.variables?.id === setup.id}
                      onClick={() => retire.mutate({ id: setup.id, request: toUpdateRequest(setup, !setup.active) })}
                    >
                      {setup.active ? 'Retire' : 'Reactivate'}
                    </Button>,
                    <Button
                      key="delete"
                      type="link"
                      size="small"
                      danger
                      aria-label={`Delete ${setup.name}`}
                      onClick={() => setDeleting(setup)}
                    >
                      Delete
                    </Button>,
                  ]}
                >
                  <Space wrap size={[4, 4]} aria-label="Timeframes">
                    {setup.timeframes.map((timeframe) => (
                      <Tag key={timeframe} color="blue">
                        {timeframe}
                      </Tag>
                    ))}
                  </Space>
                  <Typography.Paragraph style={{ marginTop: 8, marginBottom: 0 }}>
                    {plural(setup.rules.length, 'rule')} · {plural(setup.confluences.length, 'confluence')}
                  </Typography.Paragraph>
                  {setup.description && (
                    <Typography.Paragraph type="secondary" ellipsis={{ rows: 2 }} style={{ marginBottom: 0 }}>
                      {setup.description}
                    </Typography.Paragraph>
                  )}
                </Card>
              </Col>
            ))}
          </Row>
        )}
      </Spin>
      {(data?.total ?? 0) > PAGE_SIZE && (
        <Pagination
          style={{ marginTop: 16 }}
          current={page + 1}
          pageSize={PAGE_SIZE}
          total={data?.total ?? 0}
          showSizeChanger={false}
          onChange={(next) => setPage(next - 1)}
        />
      )}
      <ConfirmDialog
        title="Delete setup"
        okText="Delete"
        open={deleting !== null}
        pending={remove.isPending}
        error={remove.error}
        onConfirm={() => deleting && remove.mutate(deleting.id, { onSuccess: closeDelete })}
        onCancel={closeDelete}
      >
        <Typography.Paragraph>
          Delete the setup “{deleting?.name}”? A setup used by a trade cannot be deleted; retire it instead.
        </Typography.Paragraph>
      </ConfirmDialog>
    </>
  );
}
