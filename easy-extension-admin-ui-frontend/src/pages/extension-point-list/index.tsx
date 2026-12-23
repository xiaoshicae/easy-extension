import { CatalogCard, CodeHighlight, PageContent } from '@/components';
import { getAllExtensionPoints } from '@/services/easy-extension-api/api';
import { matchesKeyword } from '@/utils/search_util';

const matches = ({ classInfo }: API.ExtensionPointInfo, keyword: string) =>
  matchesKeyword(
    { exact: { fullName: classInfo?.fullName }, text: [classInfo?.name, classInfo?.comment] },
    keyword,
  );

const ExtensionPointListPage = () => (
  <PageContent<API.ExtensionPointInfo>
    id={(item) => item.id}
    descriptionI18nId="page.extension-point-list.desc"
    searchPlaceholderI18nId="page.extension-point-list.search-placeholder"
    dataFetcher={getAllExtensionPoints}
    searchItemFilter={matches}
    renderItem={({ classInfo, defaultImplCode }) => (
      <CatalogCard
        title={classInfo?.name}
        classInfo={classInfo}
        actions={[
          {
            key: 'source-code',
            buttonI18nId: 'page.extension-point-list.card-btn.api-define',
            titleI18nId: 'page.extension-point-list.card-modal.api-define',
            content: <CodeHighlight code={classInfo?.sourceCode || ''} language="java" />,
          },
          {
            key: 'default-implementation',
            buttonI18nId: 'page.extension-point-list.card-btn.default-impl',
            titleI18nId: 'page.extension-point-list.card-modal.default-impl',
            content: defaultImplCode && <CodeHighlight code={defaultImplCode} language="java" />,
          },
        ]}
      />
    )}
  />
);

export default ExtensionPointListPage;
