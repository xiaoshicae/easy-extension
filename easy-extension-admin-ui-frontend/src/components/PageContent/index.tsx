import type { PageContentProps } from '@/components/PageContent/types';
import { PageContainer } from '@ant-design/pro-components';
import { useRequest } from '@umijs/max';
import { Input, List, Pagination } from 'antd';
import { useMemo, useState } from 'react';
import { useIntl } from 'react-intl';
import { useSearchParams } from 'react-router-dom';
import useStyles from './style';

/** 带搜索和分页的卡片列表页；关键字保存在 url 中，可以直接链接到搜索结果 */
function PageContent<T>({
  id,
  descriptionI18nId,
  searchPlaceholderI18nId,
  pageSize = 9,
  dataFetcher,
  searchItemFilter,
  renderItem,
}: PageContentProps<T>) {
  const { styles } = useStyles();
  const intl = useIntl();

  const [searchParams, setSearchParams] = useSearchParams();
  const appliedKeyword = searchParams.get('keyword') || '';
  const [keyword, setKeyword] = useState(appliedKeyword);
  const [page, setPage] = useState(1);

  const { data, loading } = useRequest(dataFetcher);
  const matched = useMemo(
    () => ((data as T[] | undefined) ?? []).filter((item) => searchItemFilter(item, appliedKeyword)),
    [data, appliedKeyword, searchItemFilter],
  );

  const handleSearch = (value: string) => {
    setSearchParams(value ? { keyword: value } : {});
    setPage(1);
  };

  const headContent = (
    <>
      <p>{intl.formatMessage({ id: descriptionI18nId })}</p>
      <div className={styles.searchContentContainer}>
        <Input.Search
          placeholder={intl.formatMessage({ id: searchPlaceholderI18nId })}
          enterButton={intl.formatMessage({ id: 'component.search.button-name' })}
          size="large"
          onSearch={handleSearch}
          className={styles.searchContent}
          value={keyword}
          onChange={(event) => setKeyword(event.target.value)}
        />
      </div>
    </>
  );

  return (
    <PageContainer content={headContent}>
      <div className={styles.cardList}>
        <List<T>
          rowKey={id}
          loading={loading}
          grid={{ gutter: 16, xs: 1, sm: 2, md: 3, lg: 3, xl: 3, xxl: 3 }}
          dataSource={matched.slice((page - 1) * pageSize, page * pageSize)}
          renderItem={(item) => <List.Item>{renderItem(item)}</List.Item>}
        />
      </div>

      <div className={styles.pagination}>
        <Pagination
          current={page}
          pageSize={pageSize}
          showSizeChanger={false}
          onChange={setPage}
          total={matched.length}
          showTotal={(total) => (
            <p style={{ transform: 'translateY(2px)' }}>
              {intl.formatMessage({ id: 'component.pagination.show-total' }, { total })}
            </p>
          )}
        />
      </div>
    </PageContainer>
  );
}

export default PageContent;
