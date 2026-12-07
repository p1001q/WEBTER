/** 임시 저장 안내를 이미 보고 "이어서 작성"을 고른 채 등록 화면으로 넘어왔는지(한 번만 읽는다) */
let resume = false;
export const markRegistrationResume = () => {
  resume = true;
};
export const takeRegistrationResume = () => {
  const was = resume;
  resume = false;
  return was;
};
