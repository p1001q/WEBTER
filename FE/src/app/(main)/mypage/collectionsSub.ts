/** 저장한 컬렉션 탭의 하위 탭: 내가 관리하는 컬렉션, 내가 저장한 남의 컬렉션 */
export const COLLECTIONS_SUBS = ["mine", "others"] as const;
export type CollectionsSub = (typeof COLLECTIONS_SUBS)[number];
