import { CatalogCard, CodeHighlight, ExtensionPointLinks, PageContent } from '@/components';
import { getAllAbilities } from '@/services/easy-extension-api/api';
import { matchesKeyword } from '@/utils/search_util';

const matches = ({ code, classInfo }: API.AbilityInfo, keyword: string) =>
  matchesKeyword(
    {
      exact: { code, fullName: classInfo?.fullName },
      text: [code, classInfo?.name, classInfo?.comment],
    },
    keyword,
  );

const AbilityListPage = () => (
  <PageContent<API.AbilityInfo>
    id={(item) => item.code}
    descriptionI18nId="page.abilities.desc"
    searchPlaceholderI18nId="page.abilities.search-placeholder"
    dataFetcher={getAllAbilities}
    searchItemFilter={matches}
    renderItem={({ code, classInfo, implExtensionPoints }) => (
      <CatalogCard
        title={code}
        classInfo={classInfo}
        actions={[
          {
            key: 'source-code',
            buttonI18nId: 'page.abilities.card-btn.api-define',
            titleI18nId: 'page.abilities.card-modal.api-define',
            content: <CodeHighlight code={classInfo?.sourceCode || ''} language="java" />,
          },
          {
            key: 'extension-implementation',
            buttonI18nId: 'page.abilities.card-btn.ext-impl',
            titleI18nId: 'page.abilities.card-modal.ext-impl',
            content: <ExtensionPointLinks fullNames={implExtensionPoints} />,
          },
        ]}
      />
    )}
  />
);

export default AbilityListPage;
