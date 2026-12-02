import { realAuth } from "./auth/config";
import { createTeamMock } from "./mock/teamMock";
import { realTeamApi } from "./real/teamApi";
import type { TeamApi } from "./teamTypes";

/** 화면이 쓰는 팀 API. 백엔드 주소가 있으면 서버, 없으면 목업(메모리)이다 */
export const teamApi: TeamApi = realAuth ? realTeamApi : createTeamMock();
