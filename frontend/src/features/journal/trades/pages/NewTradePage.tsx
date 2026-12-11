import { Spin, Typography } from 'antd';
import { useNavigate } from 'react-router-dom';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { useCreateTrade, useTimeZone } from '../api';
import { TradeForm } from '../components/TradeForm';
import { emptyTrade, toCreateRequest, type TradeFormValues } from '../schemas';

/** JRN-02: `/journal/trades/new`, a Trade by hand at the stage the member picks; times in the profile's zone. */
export function NewTradePage() {
  usePageTitle('New trade');
  const navigate = useNavigate();
  const { timeZone, loading } = useTimeZone();
  const create = useCreateTrade();

  function submit(values: TradeFormValues) {
    create.mutate(toCreateRequest(values, timeZone), {
      onSuccess: (trade) => navigate(`/journal/trades/${trade.id}`),
    });
  }

  return (
    <>
      <Typography.Title level={2}>New trade</Typography.Title>
      {loading ? (
        <Spin />
      ) : (
        <TradeForm
          mode="create"
          defaultValues={emptyTrade()}
          submitText="Save trade"
          pending={create.isPending}
          error={create.error}
          onSubmit={submit}
          onCancel={() => navigate('/journal/trades')}
        />
      )}
    </>
  );
}
