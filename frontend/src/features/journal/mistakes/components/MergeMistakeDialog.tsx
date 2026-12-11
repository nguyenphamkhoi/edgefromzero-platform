import { Alert, Form, Modal, Select, Typography } from 'antd';
import { useState } from 'react';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useMergeMistake } from '../api';
import { mergeTargets } from '../schemas';
import { GROUP_LABELS, type MergeResult, type Mistake } from '../types';

interface MergeMistakeDialogProps {
  source: Mistake;
  /** Every Mistake the page knows; the dialog offers the active ones other than the source. */
  mistakes: readonly Mistake[];
  onMerged: (result: MergeResult) => void;
  onClose: () => void;
}

/**
 * JRN-09: "Merge into…": the source's Trades get the chosen Mistake (costs added where a Trade has both) and the
 * source is retired for good.
 */
export function MergeMistakeDialog({ source, mistakes, onMerged, onClose }: MergeMistakeDialogProps) {
  const merge = useMergeMistake();
  const [targetId, setTargetId] = useState<string | undefined>(undefined);
  const [missing, setMissing] = useState(false);
  const targets = mergeTargets(source, mistakes);

  function confirm() {
    if (!targetId) {
      setMissing(true);
      return;
    }
    merge.mutate({ id: source.id, targetId }, { onSuccess: onMerged });
  }

  return (
    <Modal
      title={`Merge “${source.name}” into…`}
      open
      okText="Merge"
      cancelText="Cancel"
      okButtonProps={{ danger: true, loading: merge.isPending }}
      onOk={confirm}
      onCancel={onClose}
      destroyOnHidden
    >
      <Typography.Paragraph>
        Trades marked “{source.name}” get the mistake you choose instead; where a trade has both, their costs are added.
        “{source.name}” is then retired and cannot be made active again.
      </Typography.Paragraph>
      <Form layout="vertical">
        <Form.Item
          label="Merge into"
          htmlFor="merge-target"
          validateStatus={missing ? 'error' : ''}
          help={missing ? 'Choose the mistake to merge into.' : undefined}
        >
          <Select
            id="merge-target"
            showSearch
            optionFilterProp="label"
            placeholder="Choose a mistake"
            value={targetId}
            onChange={(value: string) => {
              setTargetId(value);
              setMissing(false);
            }}
            options={targets.map((mistake) => ({
              value: mistake.id,
              label: `${mistake.name} (${GROUP_LABELS[mistake.group]})`,
            }))}
          />
        </Form.Item>
      </Form>
      {merge.error !== null && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={merge.error instanceof ApiError ? merge.error.message : errorMessage(undefined)}
        />
      )}
    </Modal>
  );
}
