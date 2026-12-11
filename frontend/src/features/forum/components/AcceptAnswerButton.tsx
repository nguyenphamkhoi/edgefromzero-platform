import { Button, Typography } from 'antd';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { useAcceptAnswer, useClearAcceptedAnswer } from '../api';

interface AcceptAnswerButtonProps {
  threadNumber: number;
  replyNumber: number;
  /** Whether this reply is the thread's Accepted answer now. */
  accepted: boolean;
}

/** FRM-07: "Accept answer" on a reply, or "Unaccept" on the accepted one; a refusal shows next to the button. */
export function AcceptAnswerButton({ threadNumber, replyNumber, accepted }: AcceptAnswerButtonProps) {
  const accept = useAcceptAnswer(threadNumber);
  const clear = useClearAcceptedAnswer(threadNumber);
  const error = accept.error ?? clear.error;
  const pending = accept.isPending || clear.isPending;

  return (
    <>
      {accepted ? (
        <Button
          size="small"
          loading={pending}
          onClick={() => {
            accept.reset();
            clear.mutate();
          }}
        >
          Unaccept
        </Button>
      ) : (
        <Button
          size="small"
          type="primary"
          ghost
          loading={pending}
          onClick={() => {
            clear.reset();
            accept.mutate(replyNumber);
          }}
        >
          Accept answer
        </Button>
      )}
      {error && (
        <Typography.Text type="danger" role="alert">
          {error instanceof ApiError ? error.message : errorMessage(undefined)}
        </Typography.Text>
      )}
    </>
  );
}
