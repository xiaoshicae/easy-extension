// @ts-ignore
/* eslint-disable */

declare namespace API {
  type ExtensionPointInfo = {
    id: string;
    classInfo: ClassInfo;
    defaultImplCode: string;
    scenarios: Array<string>;
    version: number;
  };

  type AbilityInfo = {
    code: string;
    implExtensionPoints: Array<string>;
    classInfo?: ClassInfo;
  };

  type BusinessInfo = {
    code: string;
    // position in the business' `abilities` order (0 = highest); the business itself sits where Self is declared
    priority: number;
    usedAbilities?: Array<UsedAbility>;
    implExtensionPoints: Array<string>;
    classInfo?: ClassInfo;
  };

  type UsedAbility = {
    abilityCode: string;
    // position in the business' `abilities` order (0 = highest)
    priority: number;
  };

  type ClassInfo = {
    name?: string;
    fullName?: string;
    sourceCode?: string;
    comment?: string;
  };

  type ConfigInfo = {
    version: string;
    docUrl?: string;
  };
}
