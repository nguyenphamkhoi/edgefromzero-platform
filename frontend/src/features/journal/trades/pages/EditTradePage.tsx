import { Alert, Divider, Spin, Typography } from 'antd';
import { useNavigate, useParams } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { TradeImagesPanel } from '../../images/components/TradeImagesPanel';
import { useTimeZone, useTrade, useUpdateTrade } from '../api';
import { TradeForm } from '../components/TradeForm';
import { toFormValues, toUpdateRequest, type TradeFormValues } from '../schemas';

/**
 * JRN-02: `/journal/trades/:id/edit`. The Trade keeps its stage: a planned or cancelled Trade edits its plan, an open or
 * closed one its plan and execution; its Exits change on the Trade's page. JRN-07: the Trade's screenshots are shown under the
 * form, each file with "Read from image" for the form's empty fields.
 */
export function EditTradePage() {
  usePageTitle('Edit trade');
  const { id = '' } = useParams();
  const navigate = useNavigate();
  const { timeZone, loading } = useTimeZone();
  const { data: trade, isPending, error } = useTrade(id);
  const update = useUpdateTrade(id);

  function submit(values: TradeFormValues) {
    if (!trade) return;
    update.mutate(toUpdateRequest(values, timeZone, trade.version), {
      onSuccess: () => navigate(`/journal/trades/${id}`),
    });
  }

  return (
    <>
      <Typography.Title level={2}>Edit trade</Typography.Title>
      {error ? (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={error instanceof ApiError ? error.message : errorMessage(undefined)}
        />
      ) : isPending || loading || !trade ? (
        <Spin />
      ) : (
        <>
          <TradeForm
            mode="edit"
            defaultValues={toFormValues(trade, timeZone)}
            currentSetup={trade.setupId && trade.setupName ? { id: trade.setupId, name: trade.setupName } : null}
            submitText="Save"
            pending={update.isPending}
            error={update.error}
            onSubmit={submit}
            onCancel={() => navigate(`/journal/trades/${id}`)}
            reading={{ tradeId: id, timeZone }}
          />
          <Divider titlePlacement="start">Screenshots</Divider>
          <TradeImagesPanel tradeId={id} />
        </>
      )}
    </>
  );
}
