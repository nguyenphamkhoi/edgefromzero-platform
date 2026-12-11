import { Alert, Form, Modal, Select, Typography } from 'antd';
import { useState } from 'react';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { usePlaceLesson, useSeriesList } from '../api';
import type { SeriesLesson } from '../types';

interface MoveLessonDialogProps {
  /** The Series the Lesson is in now; it is not offered as a target. */
  fromSeriesId: string;
  lesson: SeriesLesson;
  onClose: () => void;
}

/** CMS-04: move a Lesson to another Series, where it becomes the last Lesson; the gap here closes. */
export function MoveLessonDialog({ fromSeriesId, lesson, onClose }: MoveLessonDialogProps) {
  const list = useSeriesList(0, 100);
  const place = usePlaceLesson();
  const [target, setTarget] = useState<string | undefined>();
  const targets = (list.data?.items ?? []).filter((series) => series.id !== fromSeriesId);
  const error = list.error ?? place.error;

  function move() {
    const chosen = targets.find((series) => series.id === target);
    if (!chosen) return;
    place.mutate(
      { seriesId: chosen.id, postId: lesson.postId, position: chosen.lessonCount + 1 },
      { onSuccess: onClose },
    );
  }

  return (
    <Modal
      title="Move to another series"
      open
      okText="Move"
      cancelText="Cancel"
      okButtonProps={{ disabled: target === undefined, loading: place.isPending }}
      onOk={move}
      onCancel={onClose}
      destroyOnHidden
    >
      <Typography.Paragraph>Move “{lesson.title}” to the end of another series.</Typography.Paragraph>
      {error && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={error instanceof ApiError ? error.message : errorMessage(undefined)}
          style={{ marginBottom: 16 }}
        />
      )}
      <Form layout="vertical">
        <Form.Item label="Target series" htmlFor="move-target">
          <Select
            id="move-target"
            aria-label="Target series"
            loading={list.isPending}
            value={target}
            onChange={setTarget}
            placeholder={targets.length === 0 && !list.isPending ? 'No other series yet' : 'Choose a series'}
            options={targets.map((series) => ({ value: series.id, label: series.title }))}
          />
        </Form.Item>
      </Form>
    </Modal>
  );
}
