import { CatalogCard, CodeHighlight, ExtensionPointLinks, PageContent } from '@/components';
import {
  getAllAbilities,
  getAllBusiness,
  getAllExtensionPoints,
} from '@/services/easy-extension-api/api';
import { matchesKeyword } from '@/utils/search_util';
import { useRequest } from '@umijs/max';
import { useIntl } from 'react-intl';
import ExtensionPointInfoTable from './ExtensionPointInfoTable';

const matches = ({ code, classInfo }: API.BusinessInfo, keyword: string) =>
  matchesKeyword(
    {
      exact: { code, fullName: classInfo?.fullName },
      text: [code, classInfo?.name, classInfo?.comment],
    },
    keyword,
  );

const BusinessListPage = () => {
  const intl = useIntl();
  const { data: abilities = [] } = useRequest(getAllAbilities);
  const { data: extensionPoints = [] } = useRequest(getAllExtensionPoints);

  return (
    <PageContent<API.BusinessInfo>
      id={(item) => item.code}
      descriptionI18nId="page.businesses.desc"
      searchPlaceholderI18nId="page.businesses.search-placeholder"
      dataFetcher={getAllBusiness}
      searchItemFilter={matches}
      renderItem={(item) => (
        <CatalogCard
          title={item.code}
          classInfo={item.classInfo}
          actions={[
            {
              key: 'source-code',
              buttonI18nId: 'page.businesses.card-btn.source-code',
              titleI18nId: 'page.businesses.card-modal.source-code',
              content: <CodeHighlight code={item.classInfo?.sourceCode || ''} language="java" />,
            },
            {
              key: 'extension-implementation',
              buttonI18nId: 'page.businesses.card-btn.ext-impl',
              titleI18nId: 'page.businesses.card-modal.ext-impl',
              content:
                item.implExtensionPoints.length > 0 ? (
                  <ExtensionPointLinks fullNames={item.implExtensionPoints} />
                ) : (
                  <p>{intl.formatMessage({ id: 'page.businesses.card-modal.none-ext-impl' })}</p>
                ),
            },
            {
              key: 'used-abilities',
              buttonI18nId: 'page.businesses.card-btn.used-abilities',
              titleI18nId: 'page.businesses.card-modal.used-abilities',
              width: 1000,
              content: (
                <ExtensionPointInfoTable
                  businessInfo={item}
                  abilities={abilities}
                  extensionPoints={extensionPoints}
                />
              ),
            },
          ]}
        />
      )}
    />
  );
};

export default BusinessListPage;
