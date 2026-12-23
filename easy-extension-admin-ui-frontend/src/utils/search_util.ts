interface Searchable {
  /** 支持 `字段:值` 精确匹配的字段，如 `code:biz.retail` */
  exact: Record<string, string | undefined>;
  /** 参与模糊匹配的文本 */
  text: Array<string | undefined>;
}

/** 关键字为空时匹配全部；`字段:值` 只在字段已知时按精确匹配处理，值本身可以包含冒号 */
export const matchesKeyword = ({ exact, text }: Searchable, keyword: string): boolean => {
  if (!keyword) {
    return true;
  }
  const colon = keyword.indexOf(':');
  const field = keyword.substring(0, colon);
  if (colon > 0 && Object.keys(exact).includes(field)) {
    return exact[field] === keyword.substring(colon + 1);
  }
  const lowerCased = keyword.toLowerCase();
  return text.some((t) => t?.toLowerCase().includes(lowerCased));
};
