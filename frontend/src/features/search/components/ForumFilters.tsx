import { Button, Select, Space } from 'antd';
import { useId } from 'react';
import { useForumCategories, useForumTags } from '../../forum/api';
import type { ForumSearchFilters, SearchSolved } from '../types';

const SOLVED_OPTIONS: { value: '' | SearchSolved; label: string }[] = [
  { value: '', label: 'Any' },
  { value: 'only', label: 'Only solved' },
  { value: 'first', label: 'Solved first' },
];

/**
 * The filter bar of the forum tab of `/search/` (FRM-11): a Category, a Tag and a Solved select and a "Clear filters"
 * button. The lists are FRM-01's public Categories and FRM-02's public Tags; "Any" (an empty value) does not filter.
 */
export function ForumFilters({
  filters,
  onChange,
}: {
  filters: ForumSearchFilters;
  onChange: (next: ForumSearchFilters) => void;
}) {
  const id = useId();
  const categories = useForumCategories();
  const tags = useForumTags();
  const active = Boolean(filters.category || filters.tag || filters.solved);

  function set(next: ForumSearchFilters) {
    onChange({ ...filters, ...next });
  }

  return (
    <Space wrap align="end" style={{ marginBottom: 16 }} role="group" aria-label="Forum filters">
      <Space direction="vertical" size={4}>
        <label htmlFor={`${id}-category`}>Category</label>
        <Select<string>
          id={`${id}-category`}
          aria-label="Category"
          style={{ width: 200 }}
          value={filters.category ?? ''}
          loading={categories.isPending}
          onChange={(value) => set({ category: value || undefined })}
          options={[
            { value: '', label: 'Any category' },
            ...(categories.data ?? []).map((category) => ({ value: category.slug, label: category.name })),
          ]}
        />
      </Space>
      <Space direction="vertical" size={4}>
        <label htmlFor={`${id}-tag`}>Tag</label>
        <Select<string>
          id={`${id}-tag`}
          aria-label="Tag"
          style={{ width: 180 }}
          showSearch
          optionFilterProp="label"
          value={filters.tag ?? ''}
          loading={tags.isPending}
          onChange={(value) => set({ tag: value || undefined })}
          options={[
            { value: '', label: 'Any tag' },
            ...(tags.data ?? []).map((tag) => ({ value: tag.slug, label: tag.name })),
          ]}
        />
      </Space>
      <Space direction="vertical" size={4}>
        <label htmlFor={`${id}-solved`}>Solved</label>
        <Select<'' | SearchSolved>
          id={`${id}-solved`}
          aria-label="Solved"
          style={{ width: 150 }}
          value={filters.solved ?? ''}
          onChange={(value) => set({ solved: value || undefined })}
          options={SOLVED_OPTIONS}
        />
      </Space>
      <Button onClick={() => onChange({})} disabled={!active}>
        Clear filters
      </Button>
    </Space>
  );
}
