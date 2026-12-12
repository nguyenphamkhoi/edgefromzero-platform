import { Alert, Button, Card, Col, Empty, List, Row, Space, Spin, Switch, Tag, Typography } from 'antd';
import { useState } from 'react';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { useMistakes, useUpdateMistake } from '../api';
import { MergeMistakeDialog } from '../components/MergeMistakeDialog';
import { MistakeDialog } from '../components/MistakeDialog';
import { toUpdateRequest } from '../schemas';
import { MISTAKE_GROUPS, type MergeResult, type Mistake, type MistakeGroup } from '../types';

type Dialog = { kind: 'new'; group: MistakeGroup } | { kind: 'edit' | 'merge'; mistake: Mistake } | null;

function problem(error: unknown): string {
  return error instanceof ApiError ? error.message : errorMessage(undefined);
}

const plural = (count: number, word: string) => `${count} ${word}${count === 1 ? '' : 's'}`;

/**
 * JRN-09: `/journal/mistakes`, the member's Mistake taxonomy in four group columns: the defaults (copied on the first
 * visit) and custom ones with their trade counts; create, rename, regroup, retire, reactivate and "Merge into…".
 */
export function MistakesPage() {
  usePageTitle('Mistakes');
  const [showRetired, setShowRetired] = useState(false);
  const { data, isPending, isFetching, isError, error } = useMistakes(showRetired);
  const retire = useUpdateMistake();
  const [dialog, setDialog] = useState<Dialog>(null);
  const [merged, setMerged] = useState<string | null>(null);

  const mistakes = data ?? [];

  function onMerged(source: Mistake, result: MergeResult) {
    setMerged(`“${source.name}” was merged; ${plural(result.movedTrades, 'trade')} moved.`);
    setDialog(null);
  }

  return (
    <>
      <Typography.Title level={2}>Mistakes</Typography.Title>
      <Typography.Paragraph type="secondary">
        The mistakes you mark on your trades, in four groups. Rename, regroup or retire any of them; merge two that mean
        the same thing.
      </Typography.Paragraph>
      <Space style={{ marginBottom: 16 }} wrap>
        <Button type="primary" onClick={() => setDialog({ kind: 'new', group: 'PLAN' })}>
          New mistake
        </Button>
        <Space>
          <Switch id="show-retired" checked={showRetired} onChange={setShowRetired} />
          <label htmlFor="show-retired">Show retired</label>
        </Space>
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
      {merged && (
        <Alert
          type="success"
          showIcon
          closable
          title={merged}
          onClose={() => setMerged(null)}
          style={{ marginBottom: 16 }}
        />
      )}
      <Spin spinning={isFetching}>
        <Row gutter={[16, 16]}>
          {MISTAKE_GROUPS.map((group) => {
            const items = mistakes.filter((mistake) => mistake.group === group.value);
            return (
              <Col key={group.value} xs={24} md={12} xl={6}>
                <Card
                  role="group"
                  aria-label={`${group.label} mistakes`}
                  title={group.label}
                  extra={
                    <Button
                      size="small"
                      type="link"
                      aria-label={`New ${group.label.toLowerCase()} mistake`}
                      onClick={() => setDialog({ kind: 'new', group: group.value })}
                    >
                      Add
                    </Button>
                  }
                >
                  {!isPending && items.length === 0 ? (
                    <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="No mistakes here." />
                  ) : (
                    <List
                      dataSource={items}
                      renderItem={(mistake) => (
                        <List.Item
                          actions={[
                            <Button
                              key="edit"
                              type="link"
                              size="small"
                              aria-label={`Edit ${mistake.name}`}
                              onClick={() => setDialog({ kind: 'edit', mistake })}
                            >
                              Edit
                            </Button>,
                            mistake.mergedIntoId ? null : (
                              <Button
                                key="retire"
                                type="link"
                                size="small"
                                aria-label={`${mistake.retired ? 'Reactivate' : 'Retire'} ${mistake.name}`}
                                loading={retire.isPending && retire.variables?.id === mistake.id}
                                onClick={() =>
                                  retire.mutate({
                                    id: mistake.id,
                                    request: toUpdateRequest(mistake, { retired: !mistake.retired }),
                                  })
                                }
                              >
                                {mistake.retired ? 'Reactivate' : 'Retire'}
                              </Button>
                            ),
                            mistake.retired ? null : (
                              <Button
                                key="merge"
                                type="link"
                                size="small"
                                aria-label={`Merge ${mistake.name} into another mistake`}
                                onClick={() => setDialog({ kind: 'merge', mistake })}
                              >
                                Merge into…
                              </Button>
                            ),
                          ].filter((action) => action !== null)}
                        >
                          <Space direction="vertical" size={0}>
                            <Space size={4} wrap>
                              <Typography.Text>{mistake.name}</Typography.Text>
                              {mistake.isDefault && <Tag color="blue">Default</Tag>}
                              {mistake.mergedIntoId ? <Tag>Merged</Tag> : mistake.retired && <Tag>Retired</Tag>}
                            </Space>
                            <Typography.Text type="secondary">{plural(mistake.tradeCount, 'trade')}</Typography.Text>
                          </Space>
                        </List.Item>
                      )}
                    />
                  )}
                </Card>
              </Col>
            );
          })}
        </Row>
      </Spin>
      {dialog?.kind === 'new' && <MistakeDialog mistake={null} group={dialog.group} onClose={() => setDialog(null)} />}
      {dialog?.kind === 'edit' && <MistakeDialog mistake={dialog.mistake} onClose={() => setDialog(null)} />}
      {dialog?.kind === 'merge' && (
        <MergeMistakeDialog
          source={dialog.mistake}
          mistakes={mistakes}
          onMerged={(result) => onMerged(dialog.mistake, result)}
          onClose={() => setDialog(null)}
        />
      )}
    </>
  );
}
