import { Pagination } from 'antd';

interface PagerProps {
  /** The page shown, from 1 (the `?page=` of the address). */
  page: number;
  pageSize: number;
  total: number;
  onChange: (page: number) => void;
}

/** The page links under a list of Posts (CMS-12); hidden when everything fits on one page. */
export function Pager({ page, pageSize, total, onChange }: PagerProps) {
  return (
    <Pagination
      current={page}
      pageSize={pageSize}
      total={total}
      hideOnSinglePage
      showSizeChanger={false}
      onChange={onChange}
      style={{ marginTop: 16 }}
    />
  );
}
