import { parseModulePath } from '@/utils/path_util';
import { fullNameToShortName } from '@/utils/string_util';
import React from 'react';

const listStyle: React.CSSProperties = {
  listStyleType: 'disc',
  listStylePosition: 'outside',
  paddingLeft: 15,
};

/** 指向各扩展点搜索结果的链接列表 */
const ExtensionPointLinks: React.FC<{ fullNames: string[] }> = ({ fullNames }) => (
  <ul style={listStyle}>
    {fullNames.map((fullName) => (
      <li key={fullName}>
        <a
          href={parseModulePath('extension-points', { keyword: `fullName:${fullName}` })}
          target="_blank"
          rel="noreferrer"
        >
          {fullNameToShortName(fullName)}
        </a>
      </li>
    ))}
  </ul>
);

export default ExtensionPointLinks;
