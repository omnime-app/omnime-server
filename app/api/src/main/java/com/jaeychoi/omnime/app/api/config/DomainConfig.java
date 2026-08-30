package com.jaeychoi.omnime.app.api.config;

import java.time.Clock;
import java.time.Duration;
import java.util.Optional;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.jaeychoi.omnime.domain.asset.AssetRepository;
import com.jaeychoi.omnime.domain.asset.AssetStorage;
import com.jaeychoi.omnime.domain.asset.CompleteAssetUpload;
import com.jaeychoi.omnime.domain.asset.RequestAssetUpload;
import com.jaeychoi.omnime.domain.category.CreateCategory;
import com.jaeychoi.omnime.domain.category.DeleteCategory;
import com.jaeychoi.omnime.domain.category.ListCategories;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.category.SeedDefaultCategories;
import com.jaeychoi.omnime.domain.category.UpdateCategory;
import com.jaeychoi.omnime.domain.inquiry.InquiryRepository;
import com.jaeychoi.omnime.domain.inquiry.SubmitInquiry;
import com.jaeychoi.omnime.domain.integration.authorization.AuthorizationRequestStore;
import com.jaeychoi.omnime.domain.integration.authorization.AuthorizationStateGenerator;
import com.jaeychoi.omnime.domain.integration.authorization.CompleteIntegrationAuthorization;
import com.jaeychoi.omnime.domain.integration.authorization.StartIntegrationAuthorization;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLinkRepository;
import com.jaeychoi.omnime.domain.integration.calendar.DeleteCalendarSyncLinks;
import com.jaeychoi.omnime.domain.integration.calendar.ListCalendarSyncLinks;
import com.jaeychoi.omnime.domain.integration.calendar.UpsertCalendarSyncLinks;
import com.jaeychoi.omnime.domain.integration.connection.DisconnectIntegration;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationAccountLookup;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationOAuthGateway;
import com.jaeychoi.omnime.domain.integration.connection.ListIntegrationConnections;
import com.jaeychoi.omnime.domain.integration.connection.RefreshIntegrationConnection;
import com.jaeychoi.omnime.domain.integration.message.InboundEventGateway;
import com.jaeychoi.omnime.domain.integration.message.MessageSubscriptionGateway;
import com.jaeychoi.omnime.domain.integration.message.MessageSubscriptionRepository;
import com.jaeychoi.omnime.domain.integration.message.ReceiveIntegrationMessage;
import com.jaeychoi.omnime.domain.integration.message.ReceivedMessageRepository;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderRepository;
import com.jaeychoi.omnime.domain.integration.provider.ListIntegrationProviders;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomLookup;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomRepository;
import com.jaeychoi.omnime.domain.integration.room.ListIntegrationRooms;
import com.jaeychoi.omnime.domain.integration.room.ListSelectedIntegrationRooms;
import com.jaeychoi.omnime.domain.integration.room.ReplaceIntegrationRooms;
import com.jaeychoi.omnime.domain.interpretation.ai.AiGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleInterpretationService;
import com.jaeychoi.omnime.domain.interpretation.proposal.AcceptScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleCreator;
import com.jaeychoi.omnime.domain.interpretation.proposal.ListScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewPolicy;
import com.jaeychoi.omnime.domain.interpretation.proposal.RejectScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;
import com.jaeychoi.omnime.domain.notice.GetNotice;
import com.jaeychoi.omnime.domain.notice.ListNotices;
import com.jaeychoi.omnime.domain.notice.NoticeRepository;
import com.jaeychoi.omnime.domain.policy.GetCurrentPolicy;
import com.jaeychoi.omnime.domain.policy.Policy;
import com.jaeychoi.omnime.domain.policy.PolicyRepository;
import com.jaeychoi.omnime.domain.policy.PolicyType;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.CreateSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.DeleteSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.GetSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.ListSchedules;
import com.jaeychoi.omnime.domain.schedule.usecase.ListSchedulesInRange;
import com.jaeychoi.omnime.domain.schedule.usecase.SearchSchedules;
import com.jaeychoi.omnime.domain.schedule.usecase.UpdateSchedule;
import com.jaeychoi.omnime.domain.user.account.ChangeNickname;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;
import com.jaeychoi.omnime.domain.user.account.NicknameGenerator;
import com.jaeychoi.omnime.domain.user.account.UserProvisioner;
import com.jaeychoi.omnime.domain.user.account.UserRepository;
import com.jaeychoi.omnime.domain.user.account.WithdrawUser;
import com.jaeychoi.omnime.domain.user.auth.port.RefreshTokenStore;
import com.jaeychoi.omnime.domain.user.auth.port.SignupTokenService;
import com.jaeychoi.omnime.domain.user.auth.port.SocialIdTokenVerifier;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;
import com.jaeychoi.omnime.domain.user.auth.usecase.RefreshAccessToken;
import com.jaeychoi.omnime.domain.user.auth.usecase.SignInWithSocialIdToken;
import com.jaeychoi.omnime.domain.user.auth.usecase.SignUpWithSignupToken;
import com.jaeychoi.omnime.domain.user.auth.usecase.TokenPairIssuer;
import com.jaeychoi.omnime.domain.user.automation.AutomationSettingsRepository;
import com.jaeychoi.omnime.domain.user.automation.GetAutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.UpdateAutomationSettings;
import com.jaeychoi.omnime.domain.user.consent.ConsentType;
import com.jaeychoi.omnime.domain.user.consent.GetConsents;
import com.jaeychoi.omnime.domain.user.consent.PolicyVersionResolver;
import com.jaeychoi.omnime.domain.user.consent.RecordConsents;
import com.jaeychoi.omnime.domain.user.consent.UserConsentRepository;
import com.jaeychoi.omnime.domain.user.notification.GetNotificationSettings;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettingsRepository;
import com.jaeychoi.omnime.domain.user.notification.UpdateNotificationSettings;

@Configuration
public class DomainConfig {

    @Bean
    ScheduleInterpretationService scheduleInterpretationService(
            AiGateway aiGateway,
            ScheduleProposalRepository proposals,
            ProposalReviewPolicy reviewPolicy,
            ConfirmedScheduleCreator confirmedSchedules) {
        return new ScheduleInterpretationService(aiGateway, proposals, reviewPolicy, confirmedSchedules);
    }

    @Bean
    ListScheduleProposals listScheduleProposals(ScheduleProposalRepository proposals) {
        return new ListScheduleProposals(proposals);
    }

    @Bean
    AcceptScheduleProposal acceptScheduleProposal(
            ScheduleProposalRepository proposals, ConfirmedScheduleCreator confirmedSchedules) {
        return new AcceptScheduleProposal(proposals, confirmedSchedules);
    }

    @Bean
    RejectScheduleProposal rejectScheduleProposal(ScheduleProposalRepository proposals) {
        return new RejectScheduleProposal(proposals);
    }

    /** {@code domain:interpretation}과 {@code domain:user}를 엮는 유일한 지점. */
    @Bean
    ProposalReviewPolicy proposalReviewPolicy(GetAutomationSettings getAutomationSettings) {
        return new AutomationProposalReviewPolicy(getAutomationSettings);
    }

    /**
     * {@code domain:user}와 {@code domain:integration}을 엮는 유일한 지점. 자동화 설정의 출처 키는 열려
     * 있어 실재 여부를 도메인이 판단하지 못한다 — 연동 카탈로그를 아는 곳에서 확인한다.
     */
    @Bean
    KnownInputSourceKeys knownInputSourceKeys(IntegrationProviderRepository providers) {
        return new KnownInputSourceKeys(providers);
    }

    /** {@code domain:interpretation}과 {@code domain:schedule}을 엮는 유일한 지점. */
    @Bean
    ConfirmedScheduleCreator confirmedScheduleCreator(CreateSchedule createSchedule, GetUserProfile getUserProfile) {
        return new ProposalScheduleCreator(createSchedule, getUserProfile);
    }

    @Bean
    GetUserProfile getUserProfile(UserRepository users) {
        return new GetUserProfile(users);
    }

    @Bean
    ChangeNickname changeNickname(UserRepository users) {
        return new ChangeNickname(users);
    }

    @Bean
    GetCurrentPolicy getCurrentPolicy(PolicyRepository policies) {
        return new GetCurrentPolicy(policies);
    }

    @Bean
    TokenPairIssuer tokenPairIssuer(TokenIssuer tokenIssuer, RefreshTokenStore refreshTokens) {
        return new TokenPairIssuer(tokenIssuer, refreshTokens);
    }

    @Bean
    SignInWithSocialIdToken signInWithSocialIdToken(
            SocialIdTokenVerifier verifier,
            UserRepository users,
            TokenPairIssuer tokenPairs,
            SignupTokenService signupTokens) {
        return new SignInWithSocialIdToken(verifier, users, tokenPairs, signupTokens);
    }

    @Bean
    SignUpWithSignupToken signUpWithSignupToken(
            SignupTokenService signupTokens,
            UserRepository users,
            TokenPairIssuer tokenPairs,
            NicknameGenerator nicknames,
            UserProvisioner userProvisioner) {
        return new SignUpWithSignupToken(signupTokens, users, tokenPairs, nicknames, userProvisioner);
    }

    /** {@code domain:user}와 {@code domain:category}를 엮는 유일한 지점. 둘 다 아는 건 app:api뿐이다. */
    @Bean
    UserProvisioner userProvisioner(SeedDefaultCategories seedDefaultCategories) {
        return seedDefaultCategories::seed;
    }

    @Bean
    RefreshAccessToken refreshAccessToken(RefreshTokenStore refreshTokens, TokenPairIssuer tokenPairs) {
        return new RefreshAccessToken(refreshTokens, tokenPairs);
    }

    @Bean
    WithdrawUser withdrawUser(UserRepository users, RefreshTokenStore refreshTokens) {
        return new WithdrawUser(users, refreshTokens);
    }

    @Bean
    ListNotices listNotices(NoticeRepository notices) {
        return new ListNotices(notices, Clock.systemUTC());
    }

    @Bean
    GetNotice getNotice(NoticeRepository notices) {
        return new GetNotice(notices, Clock.systemUTC());
    }

    @Bean
    SubmitInquiry submitInquiry(InquiryRepository inquiries) {
        return new SubmitInquiry(inquiries);
    }

    @Bean
    GetNotificationSettings getNotificationSettings(
            UserRepository users, NotificationSettingsRepository notificationSettings) {
        return new GetNotificationSettings(users, notificationSettings);
    }

    @Bean
    UpdateNotificationSettings updateNotificationSettings(
            UserRepository users, NotificationSettingsRepository notificationSettings) {
        return new UpdateNotificationSettings(users, notificationSettings, Clock.systemUTC());
    }

    @Bean
    GetAutomationSettings getAutomationSettings(UserRepository users, AutomationSettingsRepository automationSettings) {
        return new GetAutomationSettings(users, automationSettings);
    }

    @Bean
    UpdateAutomationSettings updateAutomationSettings(
            UserRepository users, AutomationSettingsRepository automationSettings) {
        return new UpdateAutomationSettings(users, automationSettings);
    }

    @Bean
    CreateSchedule createSchedule(ScheduleRepository schedules) {
        return new CreateSchedule(schedules);
    }

    @Bean
    GetSchedule getSchedule(ScheduleRepository schedules) {
        return new GetSchedule(schedules);
    }

    @Bean
    ListSchedules listSchedules(ScheduleRepository schedules) {
        return new ListSchedules(schedules, Clock.systemUTC());
    }

    @Bean
    ListSchedulesInRange listSchedulesInRange(ScheduleRepository schedules) {
        return new ListSchedulesInRange(schedules);
    }

    @Bean
    SearchSchedules searchSchedules(ScheduleRepository schedules) {
        return new SearchSchedules(schedules, Clock.systemUTC());
    }

    @Bean
    UpdateSchedule updateSchedule(ScheduleRepository schedules) {
        return new UpdateSchedule(schedules);
    }

    @Bean
    DeleteSchedule deleteSchedule(ScheduleRepository schedules) {
        return new DeleteSchedule(schedules);
    }

    @Bean
    ListCategories listCategories(ScheduleCategoryRepository categories) {
        return new ListCategories(categories);
    }

    @Bean
    CreateCategory createCategory(ScheduleCategoryRepository categories) {
        return new CreateCategory(categories);
    }

    @Bean
    UpdateCategory updateCategory(ScheduleCategoryRepository categories) {
        return new UpdateCategory(categories);
    }

    @Bean
    DeleteCategory deleteCategory(ScheduleCategoryRepository categories) {
        return new DeleteCategory(categories);
    }

    @Bean
    SeedDefaultCategories seedDefaultCategories(ScheduleCategoryRepository categories) {
        return new SeedDefaultCategories(categories);
    }

    @Bean
    RecordConsents recordConsents(
            UserRepository users,
            UserConsentRepository userConsents,
            NotificationSettingsRepository notificationSettings,
            PolicyVersionResolver policyVersions) {
        return new RecordConsents(users, userConsents, notificationSettings, policyVersions, Clock.systemUTC());
    }

    /**
     * {@code domain:user}와 {@code domain:policy}를 엮는 유일한 지점. 동의 이력에 남길 약관 버전은
     * 클라이언트가 아니라 서버가 시행 중인 문서에서 읽는다.
     */
    @Bean
    PolicyVersionResolver policyVersionResolver(GetCurrentPolicy getCurrentPolicy) {
        return consentType ->
                policyTypeOf(consentType).flatMap(getCurrentPolicy::findCurrent).map(Policy::version);
    }

    private static Optional<PolicyType> policyTypeOf(ConsentType consentType) {
        return switch (consentType) {
            case TERMS_OF_SERVICE -> Optional.of(PolicyType.TERMS_OF_SERVICE);
            case PRIVACY_POLICY -> Optional.of(PolicyType.PRIVACY_POLICY);
            case AGE_14_OVER, MARKETING -> Optional.empty();
        };
    }

    @Bean
    GetConsents getConsents(UserRepository users, UserConsentRepository userConsents) {
        return new GetConsents(users, userConsents);
    }

    @Bean
    RequestAssetUpload requestAssetUpload(
            AssetRepository assets,
            AssetStorage assetStorage,
            @Value("${storage.upload-url-ttl}") Duration uploadUrlTtl) {
        return new RequestAssetUpload(assets, assetStorage, uploadUrlTtl);
    }

    @Bean
    CompleteAssetUpload completeAssetUpload(AssetRepository assets, AssetStorage assetStorage) {
        return new CompleteAssetUpload(assets, assetStorage);
    }

    @Bean
    ListIntegrationProviders listIntegrationProviders(IntegrationProviderRepository providers) {
        return new ListIntegrationProviders(providers);
    }

    @Bean
    ListCalendarSyncLinks listCalendarSyncLinks(
            IntegrationProviderRepository providers, CalendarSyncLinkRepository links) {
        return new ListCalendarSyncLinks(providers, links);
    }

    /** {@code lastSyncedAt}은 서버 시각이다. 기기 시각을 받으면 시계가 틀어진 기기가 그것을 민다. */
    @Bean
    UpsertCalendarSyncLinks upsertCalendarSyncLinks(
            IntegrationProviderRepository providers, CalendarSyncLinkRepository links) {
        return new UpsertCalendarSyncLinks(providers, links, Clock.systemUTC());
    }

    @Bean
    DeleteCalendarSyncLinks deleteCalendarSyncLinks(CalendarSyncLinkRepository links) {
        return new DeleteCalendarSyncLinks(links);
    }

    @Bean
    StartIntegrationAuthorization startIntegrationAuthorization(
            IntegrationProviderRepository providers,
            AuthorizationRequestStore authorizationRequests,
            AuthorizationStateGenerator states,
            IntegrationOAuthGateway oauth,
            @Value("${integration.state-ttl}") Duration stateTtl) {
        return new StartIntegrationAuthorization(
                providers, authorizationRequests, states, oauth, stateTtl, Clock.systemUTC());
    }

    @Bean
    CompleteIntegrationAuthorization completeIntegrationAuthorization(
            IntegrationProviderRepository providers,
            AuthorizationRequestStore authorizationRequests,
            IntegrationOAuthGateway oauth,
            IntegrationAccountLookup accounts,
            IntegrationConnectionRepository connections) {
        return new CompleteIntegrationAuthorization(
                providers, authorizationRequests, oauth, accounts, connections, Clock.systemUTC());
    }

    @Bean
    ListIntegrationConnections listIntegrationConnections(IntegrationConnectionRepository connections) {
        return new ListIntegrationConnections(connections, Clock.systemUTC());
    }

    @Bean
    RefreshIntegrationConnection refreshIntegrationConnection(
            IntegrationConnectionRepository connections,
            IntegrationOAuthGateway oauth,
            @Value("${integration.refresh-leeway}") Duration refreshLeeway) {
        return new RefreshIntegrationConnection(connections, oauth, refreshLeeway, Clock.systemUTC());
    }

    @Bean
    DisconnectIntegration disconnectIntegration(
            IntegrationConnectionRepository connections, IntegrationOAuthGateway oauth) {
        return new DisconnectIntegration(connections, oauth);
    }

    @Bean
    ListIntegrationRooms listIntegrationRooms(
            IntegrationConnectionRepository connections,
            IntegrationRoomRepository rooms,
            IntegrationRoomLookup roomLookup,
            RefreshIntegrationConnection refresh) {
        return new ListIntegrationRooms(connections, rooms, roomLookup, refresh);
    }

    @Bean
    ListSelectedIntegrationRooms listSelectedIntegrationRooms(
            IntegrationConnectionRepository connections, IntegrationRoomRepository rooms) {
        return new ListSelectedIntegrationRooms(connections, rooms);
    }

    /**
     * 선택 저장은 목록 조회 위에 선다. 이름과 소유권 확인이 두 곳에서 어긋나면 안 된다.
     *
     * <p>구독 어댑터는 제공자마다 하나씩이고 없을 수도 있다. 하나를 골라 모든 제공자에 쓰면 Webex
     * 웹훅을 만드는 어댑터가 Slack 연동의 저장에도 불려 나가므로, 고르는 일은 provider key로 하는
     * 유스케이스에 맡기고 여기서는 올라온 것을 전부 넘긴다.
     */
    @Bean
    ReplaceIntegrationRooms replaceIntegrationRooms(
            ListIntegrationRooms listIntegrationRooms,
            IntegrationRoomRepository rooms,
            IntegrationConnectionRepository connections,
            RefreshIntegrationConnection refreshIntegrationConnection,
            MessageSubscriptionRepository subscriptions,
            ObjectProvider<MessageSubscriptionGateway> subscriptionGateways) {
        return new ReplaceIntegrationRooms(
                listIntegrationRooms,
                rooms,
                connections,
                refreshIntegrationConnection,
                subscriptions,
                subscriptionGateways.stream().toList());
    }

    /**
     * 제공자별 수신 어댑터가 붙는 자리. 어댑터가 올라와 있지 않은 provider의 이벤트는 받지 않는다 —
     * 404다. 어댑터를 빈으로 더하는 것만으로 이 유스케이스가 그것을 집어 든다.
     */
    @Bean
    ReceiveIntegrationMessage receiveIntegrationMessage(
            ObjectProvider<InboundEventGateway> inboundEventGateways,
            IntegrationConnectionRepository connections,
            IntegrationRoomRepository rooms,
            ReceivedMessageRepository receivedMessages,
            RefreshIntegrationConnection refreshIntegrationConnection) {
        return new ReceiveIntegrationMessage(
                inboundEventGateways.stream().toList(),
                connections,
                rooms,
                receivedMessages,
                refreshIntegrationConnection,
                Clock.systemUTC());
    }
}
