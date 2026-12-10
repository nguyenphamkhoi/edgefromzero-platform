import { Alert, Checkbox, Form, Modal } from 'antd';
import { Controller, useForm } from 'react-hook-form';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { useSetRoles } from '../api';
import { rolesSchema, type RolesValues } from '../schemas';
import { ROLES } from '../types';

interface RolesDialogProps {
  userId: string;
  roles: string[];
  open: boolean;
  onClose: () => void;
}

/** IDN-10: the roles of the account as checkboxes; the server adds MEMBER and refuses to remove the last Administrator. */
export function RolesDialog({ userId, roles, open, onClose }: RolesDialogProps) {
  const setRoles = useSetRoles(userId);
  const {
    control,
    handleSubmit,
    reset,
    formState: { errors },
  } = useForm<RolesValues>({ resolver: zodResolver(rolesSchema), defaultValues: { roles } });

  function close() {
    setRoles.reset();
    reset({ roles });
    onClose();
  }

  function submit(values: RolesValues) {
    setRoles.mutate(values.roles, { onSuccess: close });
  }

  return (
    <Modal
      title="Change roles"
      open={open}
      okText="Save roles"
      cancelText="Cancel"
      okButtonProps={{ loading: setRoles.isPending }}
      onOk={() => void handleSubmit(submit)()}
      onCancel={close}
      destroyOnHidden
    >
      <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(submit)(e)}>
        {setRoles.error && (
          <Alert
            type="error"
            role="alert"
            showIcon
            title={setRoles.error instanceof ApiError ? setRoles.error.message : errorMessage(undefined)}
            style={{ marginBottom: 16 }}
          />
        )}
        <Controller
          name="roles"
          control={control}
          render={({ field }) => (
            <Form.Item label="Roles" validateStatus={errors.roles ? 'error' : ''} help={errors.roles?.message}>
              <Checkbox.Group
                options={ROLES.map((role) => ({ label: role, value: role, disabled: role === 'MEMBER' }))}
                value={field.value}
                onChange={(next) => field.onChange(next)}
              />
            </Form.Item>
          )}
        />
      </Form>
    </Modal>
  );
}
