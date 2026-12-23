import React from 'react';

interface PageContentProps<T> {
  id: (item: T) => React.Key;
  /** 页面说明的国际化 id */
  descriptionI18nId: string;
  searchPlaceholderI18nId: string;
  pageSize?: number;

  dataFetcher: () => Promise<{ data: T[] }>;
  searchItemFilter: (item: T, keyword: string) => boolean;
  renderItem: (item: T) => React.ReactNode;
}

export type { PageContentProps };
