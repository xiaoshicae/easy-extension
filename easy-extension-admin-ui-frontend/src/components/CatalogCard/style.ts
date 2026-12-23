import { createStyles } from 'antd-style';

const useStyles = createStyles(({ token }) => ({
  card: {
    '.ant-card-meta-title': {
      marginBottom: '12px',
      '& > a': {
        display: 'inline-block',
        maxWidth: '100%',
        color: token.colorTextHeading,
      },
    },
    '.ant-card-body:hover': {
      '.ant-card-meta-title > a': {
        color: token.colorPrimary,
      },
    },
  },
  comment: {
    height: '64px',
    whiteSpace: 'pre-line',
  },
}));

export default useStyles;
