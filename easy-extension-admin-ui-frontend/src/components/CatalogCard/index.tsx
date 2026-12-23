import LetterAvatar from '@/components/LetterAvatar';
import { Button, Card, Modal, Typography } from 'antd';
import React, { useState } from 'react';
import { useIntl } from 'react-intl';
import useStyles from './style';

export interface CatalogCardAction {
  key: string;
  /** 按钮文案的国际化 id */
  buttonI18nId: string;
  /** 弹窗标题的国际化 id */
  titleI18nId: string;
  content: React.ReactNode;
  width?: number;
}

interface CatalogCardProps {
  title?: string;
  classInfo?: API.ClassInfo;
  actions: CatalogCardAction[];
}

/** 扩展点 / 能力 / 业务共用的卡片：底部每个按钮打开一个弹窗 */
const CatalogCard: React.FC<CatalogCardProps> = ({ title, classInfo, actions }) => {
  const { styles } = useStyles();
  const intl = useIntl();
  const [opened, setOpened] = useState<CatalogCardAction>();

  return (
    <>
      <Card
        hoverable
        className={styles.card}
        actions={actions.map((action) => (
          <Button key={action.key} color="primary" variant="text" onClick={() => setOpened(action)}>
            {intl.formatMessage({ id: action.buttonI18nId })}
          </Button>
        ))}
      >
        <Card.Meta
          avatar={<LetterAvatar letter={classInfo?.name?.charAt(0).toUpperCase()} />}
          title={<a>{title}</a>}
          description={
            <Typography.Paragraph className={styles.comment} ellipsis={{ rows: 4 }}>
              {classInfo?.comment}
            </Typography.Paragraph>
          }
        />
      </Card>

      <Modal
        width={opened?.width ?? 800}
        title={opened && intl.formatMessage({ id: opened.titleI18nId })}
        footer={null}
        open={!!opened}
        onCancel={() => setOpened(undefined)}
      >
        {opened?.content}
      </Modal>
    </>
  );
};

export default CatalogCard;
