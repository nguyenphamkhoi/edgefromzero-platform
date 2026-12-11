import { Alert, Avatar, Button, Form, Input, Select, Space, Typography } from 'antd';
import { useEffect, useMemo, useRef, useState } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { PageSpinner } from '../../../shared/components/PageSpinner';
import { zodResolver } from '../../../shared/forms/zodResolver';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { useMyProfile, useRemoveAvatar, useUpdateProfile, useUploadAvatar } from '../api';
import { avatarProblem, profileSchema, type ProfileFormData, type ProfileFormValues } from '../schemas';
import type { ProfileView } from '../types';

function timeZones(current: string): string[] {
  const supported = typeof Intl.supportedValuesOf === 'function' ? Intl.supportedValuesOf('timeZone') : [];
  return Array.from(new Set(['UTC', ...supported, current]));
}

function formatDate(iso: string): string {
  return new Date(iso).toLocaleDateString('en-GB', { dateStyle: 'long' });
}

function AvatarEditor({ profile }: { profile: ProfileView }) {
  const upload = useUploadAvatar();
  const remove = useRemoveAvatar();
  const [file, setFile] = useState<File | undefined>();
  const [preview, setPreview] = useState<string | undefined>();
  const [problem, setProblem] = useState<string | undefined>();
  const input = useRef<HTMLInputElement>(null);

  function showPreview(next: File | undefined) {
    if (preview) URL.revokeObjectURL(preview);
    setPreview(next && typeof URL.createObjectURL === 'function' ? URL.createObjectURL(next) : undefined);
  }

  function choose(chosen: File | undefined) {
    const found = chosen ? avatarProblem(chosen) : undefined;
    setProblem(found);
    setFile(found ? undefined : chosen);
    showPreview(found ? undefined : chosen);
  }

  function send() {
    if (!file) return;
    upload.mutate(file, {
      onSuccess: () => {
        setFile(undefined);
        showPreview(undefined);
        if (input.current) input.current.value = '';
      },
    });
  }

  const failure = upload.error ?? remove.error;
  const message = problem ?? (failure ? (failure instanceof ApiError ? failure.message : errorMessage(undefined)) : '');

  return (
    <section aria-labelledby="avatar-heading" style={{ marginBottom: 24 }}>
      <Typography.Title level={4} id="avatar-heading">
        Avatar
      </Typography.Title>
      <Space align="center" size="large" wrap>
        <Avatar size={96} src={preview ?? profile.avatarUrl ?? undefined} alt="Your avatar">
          {profile.displayName.slice(0, 1).toUpperCase()}
        </Avatar>
        <Space orientation="vertical">
          <label htmlFor="avatar-file">Choose a PNG or JPEG image</label>
          <input
            id="avatar-file"
            ref={input}
            type="file"
            accept="image/png,image/jpeg"
            onChange={(e) => choose(e.target.files?.[0])}
          />
          <Space>
            <Button type="primary" onClick={send} disabled={!file} loading={upload.isPending}>
              Upload avatar
            </Button>
            <Button onClick={() => remove.mutate()} disabled={!profile.avatarUrl} loading={remove.isPending}>
              Remove avatar
            </Button>
          </Space>
        </Space>
      </Space>
      {message && <Alert type="error" role="alert" showIcon title={message} style={{ marginTop: 12 }} />}
    </section>
  );
}

function ProfileForm({ profile }: { profile: ProfileView }) {
  const update = useUpdateProfile();
  const zones = useMemo(() => timeZones(profile.timeZone).map((zone) => ({ value: zone, label: zone })), [profile]);
  const {
    control,
    handleSubmit,
    reset,
    setFocus,
    formState: { errors },
  } = useForm<ProfileFormValues, unknown, ProfileFormData>({
    resolver: zodResolver(profileSchema),
    defaultValues: {
      displayName: profile.displayName,
      handle: profile.handle,
      bio: profile.bio ?? '',
      websiteUrl: profile.websiteUrl ?? '',
      timeZone: profile.timeZone,
    },
  });

  const invalid = (['displayName', 'handle', 'bio', 'websiteUrl', 'timeZone'] as const).find((name) => errors[name]);
  useEffect(() => {
    if (invalid) setFocus(invalid);
  }, [invalid, errors, setFocus]);

  function submit(values: ProfileFormData) {
    update.mutate(
      {
        displayName: values.displayName,
        handle: values.handle,
        bio: values.bio,
        websiteUrl: values.websiteUrl,
        timeZone: values.timeZone,
      },
      {
        onSuccess: (saved) =>
          reset({
            displayName: saved.displayName,
            handle: saved.handle,
            bio: saved.bio ?? '',
            websiteUrl: saved.websiteUrl ?? '',
            timeZone: saved.timeZone,
          }),
      },
    );
  }

  const lockedUntil =
    profile.handleChangeableAt && new Date(profile.handleChangeableAt) > new Date()
      ? profile.handleChangeableAt
      : undefined;

  return (
    <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(submit)(e)}>
      {update.isError && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={update.error instanceof ApiError ? update.error.message : errorMessage(undefined)}
          style={{ marginBottom: 16 }}
        />
      )}
      {update.isSuccess && (
        <Alert type="success" role="status" showIcon title="Your profile is saved." style={{ marginBottom: 16 }} />
      )}
      <Controller
        name="displayName"
        control={control}
        render={({ field }) => (
          <Form.Item
            label="Display name"
            htmlFor="profile-display-name"
            validateStatus={errors.displayName ? 'error' : ''}
            help={errors.displayName?.message}
          >
            <Input {...field} id="profile-display-name" autoComplete="name" aria-invalid={!!errors.displayName} />
          </Form.Item>
        )}
      />
      <Controller
        name="handle"
        control={control}
        render={({ field }) => (
          <Form.Item
            label="Handle"
            htmlFor="profile-handle"
            validateStatus={errors.handle ? 'error' : ''}
            help={
              errors.handle?.message ??
              (lockedUntil
                ? `Handle can be changed again on ${formatDate(lockedUntil)}.`
                : 'You can change your handle once every 30 days.')
            }
          >
            <Input {...field} id="profile-handle" autoComplete="username" aria-invalid={!!errors.handle} />
          </Form.Item>
        )}
      />
      <Controller
        name="bio"
        control={control}
        render={({ field }) => (
          <Form.Item
            label="Bio"
            htmlFor="profile-bio"
            validateStatus={errors.bio ? 'error' : ''}
            help={errors.bio?.message ?? 'Plain text, at most 300 characters.'}
          >
            <Input.TextArea {...field} id="profile-bio" rows={4} aria-invalid={!!errors.bio} />
          </Form.Item>
        )}
      />
      <Controller
        name="websiteUrl"
        control={control}
        render={({ field }) => (
          <Form.Item
            label="Website"
            htmlFor="profile-website"
            validateStatus={errors.websiteUrl ? 'error' : ''}
            help={errors.websiteUrl?.message}
          >
            <Input {...field} id="profile-website" type="url" autoComplete="url" aria-invalid={!!errors.websiteUrl} />
          </Form.Item>
        )}
      />
      <Controller
        name="timeZone"
        control={control}
        render={({ field }) => (
          <Form.Item
            label="Time zone"
            htmlFor="profile-time-zone"
            validateStatus={errors.timeZone ? 'error' : ''}
            help={errors.timeZone?.message}
          >
            <Select
              {...field}
              id="profile-time-zone"
              showSearch={{ optionFilterProp: 'label' }}
              options={zones}
              aria-invalid={!!errors.timeZone}
            />
          </Form.Item>
        )}
      />
      <Button type="primary" htmlType="submit" loading={update.isPending}>
        Save profile
      </Button>
    </Form>
  );
}

export function ProfilePage() {
  usePageTitle('Profile');
  const profile = useMyProfile();

  return (
    <div style={{ maxWidth: 560 }}>
      <Typography.Title level={2}>Profile</Typography.Title>
      {profile.isPending && <PageSpinner />}
      {profile.isError && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={profile.error instanceof ApiError ? profile.error.message : errorMessage(undefined)}
        />
      )}
      {profile.data && (
        <>
          <AvatarEditor profile={profile.data} />
          <ProfileForm key={profile.data.id} profile={profile.data} />
        </>
      )}
    </div>
  );
}
