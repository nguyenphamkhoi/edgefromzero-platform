import { Select } from 'antd';
import { useForumTags } from '../api';
import { MAX_THREAD_TAGS } from '../types';

interface TagPickerProps {
  id: string;
  /** The chosen Tags by slug. */
  value: string[];
  onChange: (slugs: string[]) => void;
  onBlur?: () => void;
  invalid?: boolean;
  describedBy?: string;
}

/**
 * FRM-02: the composer's Tag picker (route group `forum-write`). Searches the Tag list by name; once three Tags are
 * chosen the others are disabled. The backend checks the limit again.
 */
export function TagPicker({ id, value, onChange, onBlur, invalid, describedBy }: TagPickerProps) {
  const tags = useForumTags();
  const full = value.length >= MAX_THREAD_TAGS;
  return (
    <Select
      id={id}
      mode="multiple"
      value={value}
      onChange={onChange}
      onBlur={onBlur}
      loading={tags.isPending}
      placeholder="Search tags"
      showSearch={{ optionFilterProp: 'label' }}
      options={(tags.data ?? []).map((tag) => ({
        value: tag.slug,
        label: tag.name,
        disabled: full && !value.includes(tag.slug),
      }))}
      notFoundContent={tags.isError ? 'The tags could not be loaded.' : 'No tags found.'}
      aria-invalid={invalid}
      aria-describedby={describedBy}
      style={{ maxWidth: 480 }}
    />
  );
}
