import { realAuth } from "./auth/config";
import type { CollectionApi } from "./collectionTypes";
import { createCollectionMock } from "./mock/collectionMock";
import { realCollectionApi } from "./real/collectionApi";

/** 화면이 쓰는 컬렉션 API. 백엔드 주소가 있으면 서버, 없으면 목업(메모리)이다 */
export const collectionApi: CollectionApi = realAuth
  ? realCollectionApi
  : createCollectionMock();
