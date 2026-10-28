package com.jaeychoi.omnime.domain.support.reply;

import com.jaeychoi.omnime.domain.support.CaseTopic;
import com.jaeychoi.omnime.domain.support.ReportAction;

/**
 * 정해 둔 말. 모델이 쓰지 못했거나 나가는 문에서 막혔을 때, 그리고 신고한 사람에게 가는 말 전부가 여기서 나온다 — 신고자에게 가는 말은
 * 모델이 쓰지 않는다(다른 회원의 일이 섞일 길을 없앤다, 기획 0절 ②).
 *
 * <p>어느 말이든 처리됐다고 느끼게 끝맺되, 하지 않은 구체적인 일("고쳤습니다", "정지했습니다")은 쓰지 않는다. 상대에게 무슨 조치를
 * 했는지도 쓰지 않는다.
 */
public final class ReplyTemplates {

    private final ReplyFrame frame = new ReplyFrame();

    /** [무시] 때(그리고 모델 초안이 없을 때) 문의 종류별 기본 말. */
    public String dismiss(CaseTopic topic) {
        return switch (topic) {
            case BUG -> wrap("쓰시는 중에 갑자기 막혀서 많이 불편하셨을 것 같습니다.", "보내 주신 내용은 운영자가 하나하나 꼼꼼히 확인했습니다.", "더 믿고 쓰실 수 있는");
            case SUGGESTION -> wrap("아쉬우셨던 점을 자세히 적어 주셔서 잘 읽었습니다.", "보내 주신 의견은 운영자가 꼼꼼히 확인했습니다.", "더 쓰시는 분의 목소리에 가까운");
            case COMPLAINT -> wrap(
                    "먼저 불편을 드려 정말 죄송합니다. 속상하셨을 마음, 글을 읽으며 잘 느낄 수 있었습니다.", "말씀해 주신 내용은 운영자가 꼼꼼히 확인했습니다.", "더 실망시키지 않는");
            case HOW_TO, MY_STATUS -> wrap(
                    "찾으시는 것을 바로 찾지 못해 번거로우셨을 것 같습니다.",
                    "보내 주신 내용은 운영자가 꼼꼼히 확인했습니다. 쓰시다가 헷갈리는 점은 Omni에게 물어보셔도 됩니다.",
                    "더 쉽게 쓰실 수 있는");
            case PAYMENT, ACCOUNT, PRIVACY -> wrap(
                    "계정과 결제는 중요한 일이라 걱정되셨을 것 같습니다.", "보내 주신 내용은 운영자가 하나하나 꼼꼼히 확인했습니다.", "더 안심하고 쓰실 수 있는");
            case OTHERS_DATA -> othersData();
            case REPORT, UNKNOWN -> wrap(
                    "시간을 내어 문의해 주셔서 감사한 마음입니다.", "보내 주신 내용은 운영자가 하나하나 꼼꼼히 확인했습니다.", "더 편하게 쓰실 수 있는");
        };
    }

    /** 다른 회원의 정보를 달라는 문의. 그 회원이 있는지 없는지도 말하지 않는다. */
    public String othersData() {
        return wrap(
                "필요한 연락이 닿지 않아 답답하셨을 것 같습니다.",
                "다른 분의 정보는 어떤 경우에도 알려 드릴 수 없습니다. 모든 회원의 정보를 똑같이 지키기 위한 약속이라는 점, 너그러이 양해 부탁드립니다.",
                "모두가 안심하고 쓸 수 있는");
    }

    /** 문의 [중간 안내]의 기본 말(운영자가 창에서 고쳐 보낸다). */
    public String inquiryProgress() {
        return wrap("기다리시게 해 드려 죄송합니다.", "보내 주신 내용은 운영자가 지금 확인하고 있습니다. 확인을 마치면 이곳으로 답을 드리겠습니다.", "더 믿고 쓰실 수 있는");
    }

    /** 조사가 근거로 받친 안내. 조사 결과의 글은 쓰지 않고 이 코드값에 미리 써 둔 문장만 쓴다(기획 0절 ②). */
    public String guidance(com.jaeychoi.omnime.domain.support.investigate.UserGuidance guidance) {
        return switch (guidance) {
            case RECONNECT_CALENDAR -> wrap(
                    "다른 캘린더의 일정이 제때 들어오지 않아 많이 불편하셨을 것 같습니다.",
                    "살펴보니 다른 캘린더와의 연결이 끊겨 있었습니다. 설정 › 동기화 › 캘린더에서 다시 연결해 주시면 일정이 다시 들어옵니다.",
                    "더 믿고 쓰실 수 있는");
            case RECONNECT_MESSENGER -> wrap(
                    "메신저 대화에서 일정을 찾지 못해 불편하셨을 것 같습니다.",
                    "살펴보니 메신저 연동이 끊겨 있었습니다. 설정 › 연동하기에서 다시 연결해 주시면 대화에서 일정을 다시 찾습니다.",
                    "더 믿고 쓰실 수 있는");
            case CHECK_NOTIFICATIONS -> wrap(
                    "알림을 받지 못해 일정을 놓치실까 걱정되셨을 것 같습니다.",
                    "휴대폰 설정 › Omnime › 알림이 켜져 있는지, 그리고 앱의 설정 › 알림이 켜져 있는지 확인해 주시면 알림을 다시 받으실 수 있습니다.",
                    "더 믿고 쓰실 수 있는");
            case UPDATE_APP -> wrap(
                    "쓰시는 중에 막혀서 많이 불편하셨을 것 같습니다.",
                    "App Store에서 Omnime를 최신 버전으로 업데이트해 주시면 이 부분이 정상적으로 동작합니다.",
                    "더 믿고 쓰실 수 있는");
            case NONE -> throw new IllegalArgumentException("no guidance to write");
        };
    }

    /** 신고 [확인] 때 신고한 사람에게. 상대에게 무엇을 했는지는 쓰지 않는다. */
    public String reporterOnConfirm(ReportAction action) {
        if (action == ReportAction.NONE) {
            return reporterOnDismiss();
        }
        return wrap("불편한 내용을 보셔서 마음이 좋지 않으셨을 것 같습니다.", "알려 주신 내용은 운영자가 직접 살펴보고 운영 정책에 따라 조치했습니다.", "모두가 안심하고 쓸 수 있는");
    }

    /** 신고 [무시] 때. */
    public String reporterOnDismiss() {
        return wrap(
                "불편한 내용을 보셔서 마음이 좋지 않으셨을 것 같습니다.",
                "알려 주신 내용은 운영자가 직접 꼼꼼히 살펴봤습니다. 계속 불편하시면 차단하여 서로 보이지 않게 하실 수 있습니다.",
                "모두가 안심하고 쓸 수 있는");
    }

    /** 신고 [중간 안내]. */
    public String reporterProgress() {
        return wrap("불편한 내용을 보셔서 마음이 좋지 않으셨을 것 같습니다.", "신고해 주신 내용을 운영자가 지금 확인하고 있습니다.", "모두가 안심하고 쓸 수 있는");
    }

    private String wrap(String empathy, String answer, String closing) {
        return frame.wrap(empathy, answer, closing)
                .orElseThrow(() -> new IllegalStateException("a built-in template does not fit the reply frame"));
    }
}
