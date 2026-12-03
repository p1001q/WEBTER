import { realAuth } from "./auth/config";
import type { FolderApi } from "./folderTypes";
import { realFolderApi } from "./real/folderApi";

/**
 * 개인 저장 폴더 API. 서버가 있어야 동작하므로 백엔드 주소가 없는(목업) 환경에서는 null이고,
 * 화면은 폴더 영역을 보이지 않는다.
 */
export const folderApi: FolderApi | null = realAuth ? realFolderApi : null;
