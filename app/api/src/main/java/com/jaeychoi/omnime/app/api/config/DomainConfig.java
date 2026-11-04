package com.jaeychoi.omnime.app.api.config;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.security.SecurityProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.app.api.config.assistant.AgentInterpretationTurns;
import com.jaeychoi.omnime.app.api.config.assistant.AnalysisDesk;
import com.jaeychoi.omnime.app.api.config.assistant.AssistantAgents;
import com.jaeychoi.omnime.app.api.config.assistant.AssistantVisibility;
import com.jaeychoi.omnime.app.api.config.assistant.AutoApply;
import com.jaeychoi.omnime.app.api.config.assistant.ClaimedCardCheck;
import com.jaeychoi.omnime.app.api.config.assistant.DismissCardTool;
import com.jaeychoi.omnime.app.api.config.assistant.EditMemoTool;
import com.jaeychoi.omnime.app.api.config.assistant.FindFreeTimeTool;
import com.jaeychoi.omnime.app.api.config.assistant.GetEditHistoryTool;
import com.jaeychoi.omnime.app.api.config.assistant.GetScheduleTool;
import com.jaeychoi.omnime.app.api.config.assistant.GetSettingsTool;
import com.jaeychoi.omnime.app.api.config.assistant.GetTeamResponsesTool;
import com.jaeychoi.omnime.app.api.config.assistant.GetTimePollTool;
import com.jaeychoi.omnime.app.api.config.assistant.GetUsageTool;
import com.jaeychoi.omnime.app.api.config.assistant.JevTurnRouter;
import com.jaeychoi.omnime.app.api.config.assistant.LastingActionFailures;
import com.jaeychoi.omnime.app.api.config.assistant.ListDeletedSchedulesTool;
import com.jaeychoi.omnime.app.api.config.assistant.ListHeldRequestsTool;
import com.jaeychoi.omnime.app.api.config.assistant.ListHolidaysTool;
import com.jaeychoi.omnime.app.api.config.assistant.ListJoinRequestsTool;
import com.jaeychoi.omnime.app.api.config.assistant.ListMemosTool;
import com.jaeychoi.omnime.app.api.config.assistant.ListOpenInvitesTool;
import com.jaeychoi.omnime.app.api.config.assistant.ListSchedulesTool;
import com.jaeychoi.omnime.app.api.config.assistant.ListSharingTool;
import com.jaeychoi.omnime.app.api.config.assistant.ListTeamMembersTool;
import com.jaeychoi.omnime.app.api.config.assistant.ListTeamSchedulesTool;
import com.jaeychoi.omnime.app.api.config.assistant.ListTeamsTool;
import com.jaeychoi.omnime.app.api.config.assistant.ListTimePollsTool;
import com.jaeychoi.omnime.app.api.config.assistant.LoggedToolCalls;
import com.jaeychoi.omnime.app.api.config.assistant.MessengerRooms;
import com.jaeychoi.omnime.app.api.config.assistant.PollDesk;
import com.jaeychoi.omnime.app.api.config.assistant.ProposalDesk;
import com.jaeychoi.omnime.app.api.config.assistant.ProposeApplicationDecisionTool;
import com.jaeychoi.omnime.app.api.config.assistant.ProposeCancelTool;
import com.jaeychoi.omnime.app.api.config.assistant.ProposeChangeTool;
import com.jaeychoi.omnime.app.api.config.assistant.ProposeCompleteTool;
import com.jaeychoi.omnime.app.api.config.assistant.ProposeCourseTool;
import com.jaeychoi.omnime.app.api.config.assistant.ProposeCreateTeamTool;
import com.jaeychoi.omnime.app.api.config.assistant.ProposeCreateTool;
import com.jaeychoi.omnime.app.api.config.assistant.ProposeCreatesTool;
import com.jaeychoi.omnime.app.api.config.assistant.ProposeDeleteTeamTool;
import com.jaeychoi.omnime.app.api.config.assistant.ProposeEditTeamTool;
import com.jaeychoi.omnime.app.api.config.assistant.ProposeInviteAnswerTool;
import com.jaeychoi.omnime.app.api.config.assistant.ProposeJoinDecisionTool;
import com.jaeychoi.omnime.app.api.config.assistant.ProposeLeaveScheduleTool;
import com.jaeychoi.omnime.app.api.config.assistant.ProposeLeaveTeamTool;
import com.jaeychoi.omnime.app.api.config.assistant.ProposeMemoDoneTool;
import com.jaeychoi.omnime.app.api.config.assistant.ProposeMemoTool;
import com.jaeychoi.omnime.app.api.config.assistant.ProposePollActionTool;
import com.jaeychoi.omnime.app.api.config.assistant.ProposePollAnswerTool;
import com.jaeychoi.omnime.app.api.config.assistant.ProposeRemoveMemberTool;
import com.jaeychoi.omnime.app.api.config.assistant.ProposeRestoreTeamTool;
import com.jaeychoi.omnime.app.api.config.assistant.ProposeRestoreTool;
import com.jaeychoi.omnime.app.api.config.assistant.ProposeRevisionTool;
import com.jaeychoi.omnime.app.api.config.assistant.ProposeSettingsTool;
import com.jaeychoi.omnime.app.api.config.assistant.ProposeShareTool;
import com.jaeychoi.omnime.app.api.config.assistant.ProposeStepsTool;
import com.jaeychoi.omnime.app.api.config.assistant.ProposeTeamApplyTool;
import com.jaeychoi.omnime.app.api.config.assistant.ProposeTeamEventTool;
import com.jaeychoi.omnime.app.api.config.assistant.ProposeTeamInviteTool;
import com.jaeychoi.omnime.app.api.config.assistant.ProposeTimePollTool;
import com.jaeychoi.omnime.app.api.config.assistant.ProposeTransferOwnerTool;
import com.jaeychoi.omnime.app.api.config.assistant.RecordingAgentModel;
import com.jaeychoi.omnime.app.api.config.assistant.RecordingAgentTurns;
import com.jaeychoi.omnime.app.api.config.assistant.RegistryAgentPrompts;
import com.jaeychoi.omnime.app.api.config.assistant.RosterShiftWrites;
import com.jaeychoi.omnime.app.api.config.assistant.SearchSchedulesTool;
import com.jaeychoi.omnime.app.api.config.assistant.SetTeamScheduleHiddenTool;
import com.jaeychoi.omnime.app.api.config.assistant.SettingsDesk;
import com.jaeychoi.omnime.app.api.config.assistant.SettledCards;
import com.jaeychoi.omnime.app.api.config.assistant.SeveralGroups;
import com.jaeychoi.omnime.app.api.config.assistant.ShareDesk;
import com.jaeychoi.omnime.app.api.config.assistant.ShareLinkCard;
import com.jaeychoi.omnime.app.api.config.assistant.ShareRemoveCard;
import com.jaeychoi.omnime.app.api.config.assistant.ShareRoleCard;
import com.jaeychoi.omnime.app.api.config.assistant.ShareStopCard;
import com.jaeychoi.omnime.app.api.config.assistant.ShowSchedulesTool;
import com.jaeychoi.omnime.app.api.config.assistant.SuggestCourseTool;
import com.jaeychoi.omnime.app.api.config.assistant.SuggestEditTool;
import com.jaeychoi.omnime.app.api.config.assistant.SuggestNewTool;
import com.jaeychoi.omnime.app.api.config.assistant.SuggestStepsTool;
import com.jaeychoi.omnime.app.api.config.assistant.TeamDesk;
import com.jaeychoi.omnime.app.api.config.assistant.TurnPhotos;
import com.jaeychoi.omnime.app.api.config.assistant.ViewPhotosTool;
import com.jaeychoi.omnime.app.api.config.assistant.WriteMemoTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.GetRosterDayTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.GetRosterRequestsTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.GetRosterStatusTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.ListMyRosterSwapsTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.ListMyShiftsTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.ListRosterCandidatesTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.ListRosterSwapApprovalsTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.ListRostersTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.ListSwapCandidatesTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.ProposeRosterActionTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.ProposeRosterAskAnswerTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.ProposeRosterAskTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.ProposeRosterCellsTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.ProposeRosterDeadlineTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.ProposeRosterGuestConversionTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.ProposeRosterGuestTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.ProposeRosterOwnerAlertTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.ProposeRosterRequestTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.ProposeRosterSwapAnswerTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.ProposeRosterSwapDecisionTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.ProposeRosterSwapTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.RosterContextPrompts;
import com.jaeychoi.omnime.app.api.config.assistant.roster.RosterDesk;
import com.jaeychoi.omnime.app.api.config.assistant.roster.RosterTurnContext;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterConfirmTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterRuleConfirmTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterSessionBackTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterSessionCards;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterSessionDesk;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterSessionPrompts;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterSessionSetTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterSessionStartTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterSessions;
import com.jaeychoi.omnime.app.api.config.assistant.roster.shift.GetShiftTotalsTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.shift.ListShiftTypesTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.shift.ProposeShiftOvertimeTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.shift.ProposeShiftTypesTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.shift.ProposeShiftsTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.shift.ShiftDesk;
import com.jaeychoi.omnime.app.api.config.support.RoutedCaseTriager;
import com.jaeychoi.omnime.app.api.config.support.SupportDecisions;
import com.jaeychoi.omnime.app.api.config.support.SupportTriageAgents;
import com.jaeychoi.omnime.app.api.controller.ActiveAccountFilter;
import com.jaeychoi.omnime.app.api.controller.UserActivityFilter;
import com.jaeychoi.omnime.domain.admin.AdminAuditLogRepository;
import com.jaeychoi.omnime.domain.admin.AdminPasswordHasher;
import com.jaeychoi.omnime.domain.admin.AdminRepository;
import com.jaeychoi.omnime.domain.admin.AdminTokenIssuer;
import com.jaeychoi.omnime.domain.admin.AuthorizeAdminAccess;
import com.jaeychoi.omnime.domain.admin.BootstrapAdmin;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;
import com.jaeychoi.omnime.domain.admin.SignInAdmin;
import com.jaeychoi.omnime.domain.admin.account.AdminAccounts;
import com.jaeychoi.omnime.domain.admin.account.ChangeAdminRole;
import com.jaeychoi.omnime.domain.admin.account.ChangeAdminStatus;
import com.jaeychoi.omnime.domain.admin.account.CreateAdminAccount;
import com.jaeychoi.omnime.domain.admin.account.ListAdminAccounts;
import com.jaeychoi.omnime.domain.admin.activity.ActivityTimelineRepository;
import com.jaeychoi.omnime.domain.admin.activity.GetUserActivity;
import com.jaeychoi.omnime.domain.admin.audit.AdminAuditLogQueries;
import com.jaeychoi.omnime.domain.admin.audit.ListAdminAuditLogs;
import com.jaeychoi.omnime.domain.admin.behavior.BehaviorEventRepository;
import com.jaeychoi.omnime.domain.admin.behavior.GetAiSendFunnel;
import com.jaeychoi.omnime.domain.admin.behavior.GetOnboardingFunnel;
import com.jaeychoi.omnime.domain.admin.behavior.GetTeamFunnels;
import com.jaeychoi.omnime.domain.admin.behavior.TeamFunnelServerCounts;
import com.jaeychoi.omnime.domain.admin.billing.GrantUserEntitlement;
import com.jaeychoi.omnime.domain.admin.billing.RevokeUserEntitlement;
import com.jaeychoi.omnime.domain.admin.billing.UserEntitlementGrants;
import com.jaeychoi.omnime.domain.admin.catalog.EventCatalog;
import com.jaeychoi.omnime.domain.admin.catalog.ExploreEvent;
import com.jaeychoi.omnime.domain.admin.catalog.GetEventCatalog;
import com.jaeychoi.omnime.domain.admin.catalog.GetUnclassifiedEvents;
import com.jaeychoi.omnime.domain.admin.catalog.UnclassifiedEventRepository;
import com.jaeychoi.omnime.domain.admin.cost.AiBudgets;
import com.jaeychoi.omnime.domain.admin.cost.AiCostRepository;
import com.jaeychoi.omnime.domain.admin.cost.CostAssumptions;
import com.jaeychoi.omnime.domain.admin.cost.GetAiCost;
import com.jaeychoi.omnime.domain.admin.directory.AdminUserDirectoryRepository;
import com.jaeychoi.omnime.domain.admin.directory.GetAdminUser;
import com.jaeychoi.omnime.domain.admin.directory.ListAdminUsers;
import com.jaeychoi.omnime.domain.admin.feature.FeatureTrendRepository;
import com.jaeychoi.omnime.domain.admin.feature.FeatureUsageRepository;
import com.jaeychoi.omnime.domain.admin.feature.GetBehaviorFeature;
import com.jaeychoi.omnime.domain.admin.feature.GetBehaviorFeatures;
import com.jaeychoi.omnime.domain.admin.feature.GetFeatureUsage;
import com.jaeychoi.omnime.domain.admin.growth.ActivationRepository;
import com.jaeychoi.omnime.domain.admin.growth.GetActivation;
import com.jaeychoi.omnime.domain.admin.home.GetHome;
import com.jaeychoi.omnime.domain.admin.home.HomeMetricsRepository;
import com.jaeychoi.omnime.domain.admin.inbox.InboxRepository;
import com.jaeychoi.omnime.domain.admin.inbox.ListInbox;
import com.jaeychoi.omnime.domain.admin.inquiry.AdminInquiryRepository;
import com.jaeychoi.omnime.domain.admin.inquiry.AnswerInquiry;
import com.jaeychoi.omnime.domain.admin.inquiry.GetAdminInquiry;
import com.jaeychoi.omnime.domain.admin.inquiry.InquiryAnswerNotices;
import com.jaeychoi.omnime.domain.admin.inquiry.ListAdminInquiries;
import com.jaeychoi.omnime.domain.admin.marketing.DeliverMarketingPushes;
import com.jaeychoi.omnime.domain.admin.marketing.FindMarketingRecipients;
import com.jaeychoi.omnime.domain.admin.marketing.GetMarketingAudience;
import com.jaeychoi.omnime.domain.admin.marketing.ListMarketingCampaigns;
import com.jaeychoi.omnime.domain.admin.marketing.MarketingAudienceRepository;
import com.jaeychoi.omnime.domain.admin.marketing.MarketingCampaignRepository;
import com.jaeychoi.omnime.domain.admin.marketing.QuietHours;
import com.jaeychoi.omnime.domain.admin.marketing.RecordMarketingPushOpen;
import com.jaeychoi.omnime.domain.admin.marketing.RequestMarketingPush;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelRepository;
import com.jaeychoi.omnime.domain.admin.metrics.GetInterpretationQuality;
import com.jaeychoi.omnime.domain.admin.metrics.GetScreeningMetrics;
import com.jaeychoi.omnime.domain.admin.metrics.InterpretationQualityRepository;
import com.jaeychoi.omnime.domain.admin.metrics.ScreeningMetricsRepository;
import com.jaeychoi.omnime.domain.admin.notice.AdminNoticeRepository;
import com.jaeychoi.omnime.domain.admin.notice.DeleteNotice;
import com.jaeychoi.omnime.domain.admin.notice.EditNotice;
import com.jaeychoi.omnime.domain.admin.notice.GetAdminNotice;
import com.jaeychoi.omnime.domain.admin.notice.ListAdminNotices;
import com.jaeychoi.omnime.domain.admin.notice.WriteNotice;
import com.jaeychoi.omnime.domain.admin.notice.image.AttachNoticeImages;
import com.jaeychoi.omnime.domain.admin.notice.image.CleanUpNoticeImages;
import com.jaeychoi.omnime.domain.admin.notice.image.CompleteNoticeImageUpload;
import com.jaeychoi.omnime.domain.admin.notice.image.NoticeImageReferences;
import com.jaeychoi.omnime.domain.admin.notice.image.NoticeImageRepository;
import com.jaeychoi.omnime.domain.admin.notice.image.NoticeImageStorage;
import com.jaeychoi.omnime.domain.admin.notice.image.RequestNoticeImageUpload;
import com.jaeychoi.omnime.domain.admin.ops.AdminSupportCaseRepository;
import com.jaeychoi.omnime.domain.admin.ops.GetAdminSupportCase;
import com.jaeychoi.omnime.domain.admin.ops.LinkOpsOperator;
import com.jaeychoi.omnime.domain.admin.ops.ListOpsOperators;
import com.jaeychoi.omnime.domain.admin.ops.OpsOperatorLinks;
import com.jaeychoi.omnime.domain.admin.ops.UnlinkOpsOperator;
import com.jaeychoi.omnime.domain.admin.prompt.ActivateAiPrompt;
import com.jaeychoi.omnime.domain.admin.prompt.AiPromptCatalog;
import com.jaeychoi.omnime.domain.admin.prompt.ListAiPrompts;
import com.jaeychoi.omnime.domain.admin.queue.ListOpsQueues;
import com.jaeychoi.omnime.domain.admin.queue.OpsQueueRepository;
import com.jaeychoi.omnime.domain.admin.registration.DeletedSchedulesRepository;
import com.jaeychoi.omnime.domain.admin.registration.GetAiRegistrations;
import com.jaeychoi.omnime.domain.admin.registration.GetDeletedSchedules;
import com.jaeychoi.omnime.domain.admin.registration.GetManualRegistrations;
import com.jaeychoi.omnime.domain.admin.registration.RegistrationMetricsRepository;
import com.jaeychoi.omnime.domain.admin.report.AdminReportRepository;
import com.jaeychoi.omnime.domain.admin.report.GetAdminReport;
import com.jaeychoi.omnime.domain.admin.report.GetModerationStats;
import com.jaeychoi.omnime.domain.admin.report.ListAdminReports;
import com.jaeychoi.omnime.domain.admin.report.ModerationStatsRepository;
import com.jaeychoi.omnime.domain.admin.report.ReporterNotices;
import com.jaeychoi.omnime.domain.admin.report.ResolveReport;
import com.jaeychoi.omnime.domain.admin.report.UserModerationCounts;
import com.jaeychoi.omnime.domain.admin.screentime.GetScreenTime;
import com.jaeychoi.omnime.domain.admin.screentime.ScreenTimeRepository;
import com.jaeychoi.omnime.domain.admin.settings.GetBehaviorSettings;
import com.jaeychoi.omnime.domain.admin.settings.SettingsBehaviorRepository;
import com.jaeychoi.omnime.domain.admin.snapshot.CollectOpsSnapshot;
import com.jaeychoi.omnime.domain.admin.snapshot.GetOpsSnapshot;
import com.jaeychoi.omnime.domain.admin.snapshot.GetOpsTrend;
import com.jaeychoi.omnime.domain.admin.snapshot.OpsProcessReadings;
import com.jaeychoi.omnime.domain.admin.snapshot.OpsQueueReadings;
import com.jaeychoi.omnime.domain.admin.snapshot.OpsRedisReadings;
import com.jaeychoi.omnime.domain.admin.snapshot.OpsSnapshotHistory;
import com.jaeychoi.omnime.domain.admin.snapshot.OpsSnapshotStore;
import com.jaeychoi.omnime.domain.admin.suspension.AdminUserSuspensions;
import com.jaeychoi.omnime.domain.admin.suspension.SuspendUser;
import com.jaeychoi.omnime.domain.admin.team.AdminTeamRepository;
import com.jaeychoi.omnime.domain.admin.team.GetAdminTeam;
import com.jaeychoi.omnime.domain.admin.team.GetTeamStats;
import com.jaeychoi.omnime.domain.admin.team.ListAdminTeams;
import com.jaeychoi.omnime.domain.admin.team.ModerateTeam;
import com.jaeychoi.omnime.domain.admin.team.TeamModerationEffects;
import com.jaeychoi.omnime.domain.admin.team.TeamStatsRepository;
import com.jaeychoi.omnime.domain.admin.usage.GetRetention;
import com.jaeychoi.omnime.domain.admin.usage.GetUsage;
import com.jaeychoi.omnime.domain.admin.usage.UsageMetricsRepository;
import com.jaeychoi.omnime.domain.admin.word.AddBannedWords;
import com.jaeychoi.omnime.domain.admin.word.BannedWordCatalog;
import com.jaeychoi.omnime.domain.admin.word.ListBannedWords;
import com.jaeychoi.omnime.domain.admin.word.RemoveBannedWord;
import com.jaeychoi.omnime.domain.admin.worker.KnownWorkers;
import com.jaeychoi.omnime.domain.admin.worker.ListWorkerRuns;
import com.jaeychoi.omnime.domain.admin.worker.PruneWorkerRunFailures;
import com.jaeychoi.omnime.domain.admin.worker.WorkerRunRepository;
import com.jaeychoi.omnime.domain.analytics.AnalyticsEventRepository;
import com.jaeychoi.omnime.domain.analytics.RecordAnalyticsEvents;
import com.jaeychoi.omnime.domain.analytics.RecordUserActivity;
import com.jaeychoi.omnime.domain.analytics.UserActivityRepository;
import com.jaeychoi.omnime.domain.appversion.AppVersionPolicyRepository;
import com.jaeychoi.omnime.domain.appversion.GetAppVersionPolicy;
import com.jaeychoi.omnime.domain.appversion.ManageAppVersionPolicies;
import com.jaeychoi.omnime.domain.asset.AssetNotFoundException;
import com.jaeychoi.omnime.domain.asset.AssetReadUrlCache;
import com.jaeychoi.omnime.domain.asset.AssetRepository;
import com.jaeychoi.omnime.domain.asset.AssetStatus;
import com.jaeychoi.omnime.domain.asset.AssetStorage;
import com.jaeychoi.omnime.domain.asset.CompleteAssetUpload;
import com.jaeychoi.omnime.domain.asset.GetAssetReadUrl;
import com.jaeychoi.omnime.domain.asset.RequestAssetUpload;
import com.jaeychoi.omnime.domain.assistant.AgentCatalog;
import com.jaeychoi.omnime.domain.assistant.AgentModel;
import com.jaeychoi.omnime.domain.assistant.AgentRunner;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.action.PendingActionStore;
import com.jaeychoi.omnime.domain.assistant.action.PendingActions;
import com.jaeychoi.omnime.domain.assistant.conversation.AgentTurnStore;
import com.jaeychoi.omnime.domain.assistant.conversation.AnswerTurn;
import com.jaeychoi.omnime.domain.assistant.conversation.ConversationDrafts;
import com.jaeychoi.omnime.domain.assistant.conversation.ConversationStore;
import com.jaeychoi.omnime.domain.assistant.conversation.OpenConversation;
import com.jaeychoi.omnime.domain.assistant.conversation.ToolResultCompaction;
import com.jaeychoi.omnime.domain.assistant.ref.ConversationRefs;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.AskAgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolGate;
import com.jaeychoi.omnime.domain.billing.GetUserBillingOverview;
import com.jaeychoi.omnime.domain.billing.PlanCatalog;
import com.jaeychoi.omnime.domain.billing.PlanId;
import com.jaeychoi.omnime.domain.billing.PlanLimits;
import com.jaeychoi.omnime.domain.billing.ResolveUserPlan;
import com.jaeychoi.omnime.domain.billing.grant.EntitlementGrantRepository;
import com.jaeychoi.omnime.domain.billing.grant.GrantEntitlement;
import com.jaeychoi.omnime.domain.billing.notification.HandleStoreNotification;
import com.jaeychoi.omnime.domain.billing.notification.StoreNotificationLog;
import com.jaeychoi.omnime.domain.billing.notification.StoreNotificationVerifier;
import com.jaeychoi.omnime.domain.billing.notification.SubscriptionStateRepository;
import com.jaeychoi.omnime.domain.billing.purchase.ProductCatalog;
import com.jaeychoi.omnime.domain.billing.purchase.RecordStorePurchase;
import com.jaeychoi.omnime.domain.billing.purchase.StorePurchaseRepository;
import com.jaeychoi.omnime.domain.billing.purchase.StoreTransactionVerifier;
import com.jaeychoi.omnime.domain.category.CategoryLimit;
import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.CategoryTypeChangePlan;
import com.jaeychoi.omnime.domain.category.CategoryUsage;
import com.jaeychoi.omnime.domain.category.ChangeCategoryType;
import com.jaeychoi.omnime.domain.category.CreateCategory;
import com.jaeychoi.omnime.domain.category.DeleteCategory;
import com.jaeychoi.omnime.domain.category.ListCategories;
import com.jaeychoi.omnime.domain.category.PreviewCategoryTypeChange;
import com.jaeychoi.omnime.domain.category.RecommendCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.category.SeedDefaultCategories;
import com.jaeychoi.omnime.domain.category.SharedCategoryColor;
import com.jaeychoi.omnime.domain.category.SharedCategoryColors;
import com.jaeychoi.omnime.domain.category.UpdateCategory;
import com.jaeychoi.omnime.domain.category.shift.CategoryShiftTypes;
import com.jaeychoi.omnime.domain.category.shift.ListCategoryShiftTypes;
import com.jaeychoi.omnime.domain.category.shift.ReplaceCategoryShiftTypes;
import com.jaeychoi.omnime.domain.holiday.BackfillHolidays;
import com.jaeychoi.omnime.domain.holiday.HolidayCalendarSource;
import com.jaeychoi.omnime.domain.holiday.HolidayRepository;
import com.jaeychoi.omnime.domain.holiday.HolidayRuleRepository;
import com.jaeychoi.omnime.domain.holiday.HolidayYearCoverageRepository;
import com.jaeychoi.omnime.domain.holiday.ListHolidays;
import com.jaeychoi.omnime.domain.holiday.SyncHolidays;
import com.jaeychoi.omnime.domain.inquiry.CountUnreadInquiryAnswers;
import com.jaeychoi.omnime.domain.inquiry.GetMyInquiry;
import com.jaeychoi.omnime.domain.inquiry.InquiryInbox;
import com.jaeychoi.omnime.domain.inquiry.InquiryRepository;
import com.jaeychoi.omnime.domain.inquiry.ListMyInquiries;
import com.jaeychoi.omnime.domain.inquiry.SubmitInquiry;
import com.jaeychoi.omnime.domain.integration.authorization.AuthorizationRequestStore;
import com.jaeychoi.omnime.domain.integration.authorization.AuthorizationStateGenerator;
import com.jaeychoi.omnime.domain.integration.authorization.CompleteIntegrationAuthorization;
import com.jaeychoi.omnime.domain.integration.authorization.IntegrationQuota;
import com.jaeychoi.omnime.domain.integration.authorization.StartIntegrationAuthorization;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncIdentityRepository;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLinkRepository;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncSecretGenerator;
import com.jaeychoi.omnime.domain.integration.calendar.GetCalendarSyncIdentity;
import com.jaeychoi.omnime.domain.integration.calendar.disconnect.CalendarSyncStateRepository;
import com.jaeychoi.omnime.domain.integration.calendar.disconnect.DisconnectCalendarSync;
import com.jaeychoi.omnime.domain.integration.calendar.disconnect.GetCalendarSyncState;
import com.jaeychoi.omnime.domain.integration.calendar.disconnect.ListSyncedSchedulePairs;
import com.jaeychoi.omnime.domain.integration.calendar.disconnect.SyncedSchedulePairs;
import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarAccountRepository;
import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarImportCadence;
import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarImportSource;
import com.jaeychoi.omnime.domain.integration.calendarimport.ConnectCalendarAccount;
import com.jaeychoi.omnime.domain.integration.calendarimport.DisconnectCalendarAccount;
import com.jaeychoi.omnime.domain.integration.calendarimport.ExternalCalendarReader;
import com.jaeychoi.omnime.domain.integration.calendarimport.GetCalendarAccount;
import com.jaeychoi.omnime.domain.integration.calendarimport.ImportedEventWriter;
import com.jaeychoi.omnime.domain.integration.calendarimport.SyncCalendarAccount;
import com.jaeychoi.omnime.domain.integration.calendarimport.SyncDueCalendarAccounts;
import com.jaeychoi.omnime.domain.integration.connection.DisconnectIntegration;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationAccountLookup;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationOAuthGateway;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationTokenTouchLock;
import com.jaeychoi.omnime.domain.integration.connection.ListTeamIntegrations;
import com.jaeychoi.omnime.domain.integration.connection.RefreshIntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.RefreshTeamIntegration;
import com.jaeychoi.omnime.domain.integration.connection.TouchIntegrationConnections;
import com.jaeychoi.omnime.domain.integration.message.InboundEventGateway;
import com.jaeychoi.omnime.domain.integration.message.MessageScreeningGateway;
import com.jaeychoi.omnime.domain.integration.message.ReceiveIntegrationMessage;
import com.jaeychoi.omnime.domain.integration.message.ReceivedMessageRepository;
import com.jaeychoi.omnime.domain.integration.message.SeenMessageMemory;
import com.jaeychoi.omnime.domain.integration.message.StoreScreenedMessage;
import com.jaeychoi.omnime.domain.integration.message.bundle.ClaimRoomBundles;
import com.jaeychoi.omnime.domain.integration.message.bundle.GatherRoomMessages;
import com.jaeychoi.omnime.domain.integration.message.bundle.RoomBundleBin;
import com.jaeychoi.omnime.domain.integration.message.bundle.RoomBundleRules;
import com.jaeychoi.omnime.domain.integration.message.membership.RoomMembershipGateway;
import com.jaeychoi.omnime.domain.integration.message.membership.RoomMembershipMemory;
import com.jaeychoi.omnime.domain.integration.message.membership.VerifyRoomMembership;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscriptionGateway;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscriptionRepository;
import com.jaeychoi.omnime.domain.integration.poll.DispatchPolledMessages;
import com.jaeychoi.omnime.domain.integration.poll.IntegrationPollCadence;
import com.jaeychoi.omnime.domain.integration.poll.PollDueRooms;
import com.jaeychoi.omnime.domain.integration.poll.PolledMessageOutbox;
import com.jaeychoi.omnime.domain.integration.poll.PolledRoomRepository;
import com.jaeychoi.omnime.domain.integration.poll.PrunePolledRooms;
import com.jaeychoi.omnime.domain.integration.poll.RoomPostReader;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderRepository;
import com.jaeychoi.omnime.domain.integration.provider.ListIntegrationProviders;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomLookup;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomQuota;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomRepository;
import com.jaeychoi.omnime.domain.integration.room.ListIntegrationRooms;
import com.jaeychoi.omnime.domain.integration.room.ListSelectedIntegrationRooms;
import com.jaeychoi.omnime.domain.integration.room.ReplaceIntegrationRooms;
import com.jaeychoi.omnime.domain.integration.team.DetachTeamIntegrations;
import com.jaeychoi.omnime.domain.integration.team.IntegrationTeams;
import com.jaeychoi.omnime.domain.interpretation.ai.AskedTeamMembers;
import com.jaeychoi.omnime.domain.interpretation.ai.CheckFixedScheduleTarget;
import com.jaeychoi.omnime.domain.interpretation.ai.DetectDuplicateSchedule;
import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationImage;
import com.jaeychoi.omnime.domain.interpretation.ai.OpenInvites;
import com.jaeychoi.omnime.domain.interpretation.ai.RelevanceAnchorRepository;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleInterpretationService;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleTargetFinder;
import com.jaeychoi.omnime.domain.interpretation.ai.ScreenMessageRelevance;
import com.jaeychoi.omnime.domain.interpretation.ai.TeamDuplicateLookup;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.RecordingDecisionGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.ActivatePromptVersion;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptCatalog;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptRegistry;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptVersions;
import com.jaeychoi.omnime.domain.interpretation.ai.split.AgentAnalysis;
import com.jaeychoi.omnime.domain.interpretation.ai.split.RoomRelevance;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiCostBudget;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiCostBudgets;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsageLedger;
import com.jaeychoi.omnime.domain.interpretation.conversation.ListAiConversation;
import com.jaeychoi.omnime.domain.interpretation.job.AssistantTurns;
import com.jaeychoi.omnime.domain.interpretation.job.AvailableTeams;
import com.jaeychoi.omnime.domain.interpretation.job.CalendarMonthQuotaPeriods;
import com.jaeychoi.omnime.domain.interpretation.job.EnqueueInterpretation;
import com.jaeychoi.omnime.domain.interpretation.job.GetInterpretationHistoryEntry;
import com.jaeychoi.omnime.domain.interpretation.job.GetInterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.HeldInterpretations;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEvent;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEventPublisher;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationImageResolver;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobQueue;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationQuota;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationTextLimit;
import com.jaeychoi.omnime.domain.interpretation.job.JobAnswers;
import com.jaeychoi.omnime.domain.interpretation.job.ListInterpretationHistory;
import com.jaeychoi.omnime.domain.interpretation.job.ListRequestProposals;
import com.jaeychoi.omnime.domain.interpretation.job.MessageMention;
import com.jaeychoi.omnime.domain.interpretation.job.PromoteWaitingBundle;
import com.jaeychoi.omnime.domain.interpretation.job.RetryInterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.RunInterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.SupersedeRetriedProposals;
import com.jaeychoi.omnime.domain.interpretation.job.SweepInterpretationJobs;
import com.jaeychoi.omnime.domain.interpretation.proposal.AcceptScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ChosenTargetLookup;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleCreator;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleMutator;
import com.jaeychoi.omnime.domain.interpretation.proposal.ListScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewPolicy;
import com.jaeychoi.omnime.domain.interpretation.proposal.RejectScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleCategoryChecker;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleStepsLookup;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetTimesLookup;
import com.jaeychoi.omnime.domain.interpretation.proposal.category.RecommendProposalCategories;
import com.jaeychoi.omnime.domain.interpretation.proposal.category.RecommendedCategories;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.ItineraryCourses;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.CancelledSchedules;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.EditedSteps;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoWindow;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarViewLookup;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarViewRepository;
import com.jaeychoi.omnime.domain.interpretation.view.ListRequestViews;
import com.jaeychoi.omnime.domain.interpretation.view.ListViewMatches;
import com.jaeychoi.omnime.domain.memo.DeleteMemo;
import com.jaeychoi.omnime.domain.memo.EditMemo;
import com.jaeychoi.omnime.domain.memo.GetMemo;
import com.jaeychoi.omnime.domain.memo.ListMemos;
import com.jaeychoi.omnime.domain.memo.MemoRepository;
import com.jaeychoi.omnime.domain.memo.MemoText;
import com.jaeychoi.omnime.domain.memo.TakeMemos;
import com.jaeychoi.omnime.domain.memo.WriteMemo;
import com.jaeychoi.omnime.domain.moderation.block.BlockPeople;
import com.jaeychoi.omnime.domain.moderation.block.BlockSides;
import com.jaeychoi.omnime.domain.moderation.block.BlockUser;
import com.jaeychoi.omnime.domain.moderation.block.ListBlockedUsers;
import com.jaeychoi.omnime.domain.moderation.block.PreviewBlock;
import com.jaeychoi.omnime.domain.moderation.block.UnblockUser;
import com.jaeychoi.omnime.domain.moderation.block.UserBlocks;
import com.jaeychoi.omnime.domain.moderation.report.ReportTargets;
import com.jaeychoi.omnime.domain.moderation.report.Reports;
import com.jaeychoi.omnime.domain.moderation.report.SubmitReport;
import com.jaeychoi.omnime.domain.moderation.report.UserEncounters;
import com.jaeychoi.omnime.domain.moderation.report.inbox.CountUnreadReports;
import com.jaeychoi.omnime.domain.moderation.report.inbox.GetMyReport;
import com.jaeychoi.omnime.domain.moderation.report.inbox.ListMyReports;
import com.jaeychoi.omnime.domain.moderation.report.inbox.ReportInbox;
import com.jaeychoi.omnime.domain.moderation.word.BannedWords;
import com.jaeychoi.omnime.domain.moderation.word.ContentFilter;
import com.jaeychoi.omnime.domain.notice.GetNotice;
import com.jaeychoi.omnime.domain.notice.ListNotices;
import com.jaeychoi.omnime.domain.notice.NoticeBodyReader;
import com.jaeychoi.omnime.domain.notice.NoticeImageSizes;
import com.jaeychoi.omnime.domain.notice.NoticeRepository;
import com.jaeychoi.omnime.domain.notification.ActiveUserChecker;
import com.jaeychoi.omnime.domain.notification.DeviceTokenRepository;
import com.jaeychoi.omnime.domain.notification.PushDeliveryLedger;
import com.jaeychoi.omnime.domain.notification.PushGateway;
import com.jaeychoi.omnime.domain.notification.PushRecipientPolicy;
import com.jaeychoi.omnime.domain.notification.PushSenderBlocks;
import com.jaeychoi.omnime.domain.notification.RegisterDeviceToken;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;
import com.jaeychoi.omnime.domain.notification.UnregisterDeviceToken;
import com.jaeychoi.omnime.domain.policy.GetCurrentPolicy;
import com.jaeychoi.omnime.domain.policy.Policy;
import com.jaeychoi.omnime.domain.policy.PolicyRepository;
import com.jaeychoi.omnime.domain.policy.PolicyType;
import com.jaeychoi.omnime.domain.roster.RosterHolidays;
import com.jaeychoi.omnime.domain.roster.RosterLimits;
import com.jaeychoi.omnime.domain.roster.RosterNotesLimit;
import com.jaeychoi.omnime.domain.roster.RosterTeams;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.ask.AskRosterMember;
import com.jaeychoi.omnime.domain.roster.ask.RosterAsks;
import com.jaeychoi.omnime.domain.roster.manage.AssignRosterShifts;
import com.jaeychoi.omnime.domain.roster.manage.CheckRoster;
import com.jaeychoi.omnime.domain.roster.manage.ConvertRosterGuest;
import com.jaeychoi.omnime.domain.roster.manage.CreateRoster;
import com.jaeychoi.omnime.domain.roster.manage.DeleteRoster;
import com.jaeychoi.omnime.domain.roster.manage.EditRosterCells;
import com.jaeychoi.omnime.domain.roster.manage.EditRosterMembers;
import com.jaeychoi.omnime.domain.roster.manage.RosterGate;
import com.jaeychoi.omnime.domain.roster.manage.SetRosterDayDemand;
import com.jaeychoi.omnime.domain.roster.manage.StartRosterEditing;
import com.jaeychoi.omnime.domain.roster.manage.UpdateRoster;
import com.jaeychoi.omnime.domain.roster.manage.ViewRosters;
import com.jaeychoi.omnime.domain.roster.publish.PublishRoster;
import com.jaeychoi.omnime.domain.roster.publish.RosterCalendar;
import com.jaeychoi.omnime.domain.roster.publish.RosterEvents;
import com.jaeychoi.omnime.domain.roster.request.AdvanceRosterRequests;
import com.jaeychoi.omnime.domain.roster.request.RosterRequestEvents;
import com.jaeychoi.omnime.domain.roster.request.RosterRequestWindow;
import com.jaeychoi.omnime.domain.roster.request.RosterRequests;
import com.jaeychoi.omnime.domain.roster.request.SubmitRosterRequest;
import com.jaeychoi.omnime.domain.roster.request.ViewRosterRequests;
import com.jaeychoi.omnime.domain.roster.solve.ChooseRosterCandidate;
import com.jaeychoi.omnime.domain.roster.solve.QueueRosterSolve;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveEvents;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveQueue;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveRuns;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveSettings;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolver;
import com.jaeychoi.omnime.domain.roster.solve.RunRosterSolve;
import com.jaeychoi.omnime.domain.roster.solve.StartRosterSolve;
import com.jaeychoi.omnime.domain.roster.solve.SweepRosterSolveRuns;
import com.jaeychoi.omnime.domain.roster.solve.ViewRosterSolve;
import com.jaeychoi.omnime.domain.roster.swap.AnswerRosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.CloseStaleRosterSwaps;
import com.jaeychoi.omnime.domain.roster.swap.ExpireRosterSwaps;
import com.jaeychoi.omnime.domain.roster.swap.RequestRosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.RosterBlocks;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwapEvents;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwaps;
import com.jaeychoi.omnime.domain.roster.swap.ViewRosterSwaps;
import com.jaeychoi.omnime.domain.roster.template.DeleteRosterTemplate;
import com.jaeychoi.omnime.domain.roster.template.ListRosterTemplates;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplates;
import com.jaeychoi.omnime.domain.roster.template.SaveRosterTemplate;
import com.jaeychoi.omnime.domain.roster.view.ListRosterCards;
import com.jaeychoi.omnime.domain.roster.view.ViewPublishedRoster;
import com.jaeychoi.omnime.domain.schedule.block.BlockPairQueries;
import com.jaeychoi.omnime.domain.schedule.block.SeparateBlockedPair;
import com.jaeychoi.omnime.domain.schedule.conflict.FindScheduleConflicts;
import com.jaeychoi.omnime.domain.schedule.course.AddCourseStops;
import com.jaeychoi.omnime.domain.schedule.course.ChangeCourseStop;
import com.jaeychoi.omnime.domain.schedule.course.CourseStopLimits;
import com.jaeychoi.omnime.domain.schedule.course.CourseStops;
import com.jaeychoi.omnime.domain.schedule.course.DeleteCourseStop;
import com.jaeychoi.omnime.domain.schedule.course.ListCourseStops;
import com.jaeychoi.omnime.domain.schedule.course.ReviseCourse;
import com.jaeychoi.omnime.domain.schedule.deletion.DeletedSchedules;
import com.jaeychoi.omnime.domain.schedule.deletion.ListDeletedSchedules;
import com.jaeychoi.omnime.domain.schedule.deletion.RestoreSchedule;
import com.jaeychoi.omnime.domain.schedule.history.ListScheduleEditHistory;
import com.jaeychoi.omnime.domain.schedule.history.RecordScheduleEdit;
import com.jaeychoi.omnime.domain.schedule.history.ScheduleEditHistory;
import com.jaeychoi.omnime.domain.schedule.notes.ScheduleNotes;
import com.jaeychoi.omnime.domain.schedule.occurrence.CancelOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.PreviewSeriesEdit;
import com.jaeychoi.omnime.domain.schedule.occurrence.RestoreOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ReviseOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleSeriesSplits;
import com.jaeychoi.omnime.domain.schedule.occurrence.SplitScheduleSeries;
import com.jaeychoi.omnime.domain.schedule.overtime.AskShiftOvertimes;
import com.jaeychoi.omnime.domain.schedule.overtime.DropShiftOvertimes;
import com.jaeychoi.omnime.domain.schedule.overtime.RecordShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftOvertimeAsks;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftOvertimeEvents;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftOvertimes;
import com.jaeychoi.omnime.domain.schedule.port.BlockedPeople;
import com.jaeychoi.omnime.domain.schedule.port.DeadlineCategories;
import com.jaeychoi.omnime.domain.schedule.port.ExternalCalendarPairs;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.port.UnsplittableCategories;
import com.jaeychoi.omnime.domain.schedule.sharing.DeleteOrLeaveSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.EditSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.JoinedScheduleQueries;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.SchedulesWithJoined;
import com.jaeychoi.omnime.domain.schedule.sharing.UpdateSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.link.AcceptShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.CreateShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.EditShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.GetScheduleSharing;
import com.jaeychoi.omnime.domain.schedule.sharing.link.PreviewShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.RevokeShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLinks;
import com.jaeychoi.omnime.domain.schedule.sharing.link.SharingAllowance;
import com.jaeychoi.omnime.domain.schedule.sharing.link.SharingAllowances;
import com.jaeychoi.omnime.domain.schedule.sharing.manage.ListMySharing;
import com.jaeychoi.omnime.domain.schedule.sharing.manage.ManageScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.manage.MySharing;
import com.jaeychoi.omnime.domain.schedule.sharing.manage.StopSharing;
import com.jaeychoi.omnime.domain.schedule.sharing.together.CheckOccurrence;
import com.jaeychoi.omnime.domain.schedule.sharing.together.CheckedCompletions;
import com.jaeychoi.omnime.domain.schedule.sharing.together.TogetherChallenges;
import com.jaeychoi.omnime.domain.schedule.sharing.together.TogetherLedger;
import com.jaeychoi.omnime.domain.schedule.shift.CreateShiftSchedules;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftBatchLimit;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftDays;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftTypes;
import com.jaeychoi.omnime.domain.schedule.step.ListScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ReplaceScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStepChecks;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.SetScheduleStepDone;
import com.jaeychoi.omnime.domain.schedule.team.ScheduleShifts;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleBadges;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleEvents;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.create.ChangeParticipantsCanEdit;
import com.jaeychoi.omnime.domain.schedule.team.create.CreateTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.create.IncludeInTeamAnniversaries;
import com.jaeychoi.omnime.domain.schedule.team.expiry.ExpireTeamScheduleRequests;
import com.jaeychoi.omnime.domain.schedule.team.handover.DetachFromTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.handover.FindUpcomingTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.handover.HideTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.handover.TeamScheduleOwners;
import com.jaeychoi.omnime.domain.schedule.team.list.CountOpenUpcomingTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.list.GlanceMyTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.list.ListAnswerableInvites;
import com.jaeychoi.omnime.domain.schedule.team.list.ListMyTeamRequests;
import com.jaeychoi.omnime.domain.schedule.team.list.ListTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.list.TeamScheduleQueries;
import com.jaeychoi.omnime.domain.schedule.team.reconfirm.TeamScheduleChanges;
import com.jaeychoi.omnime.domain.schedule.team.respond.AnswerTeamInvite;
import com.jaeychoi.omnime.domain.schedule.team.respond.AnswerTeamReconfirm;
import com.jaeychoi.omnime.domain.schedule.team.respond.ApplyToTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.respond.DecideTeamApplication;
import com.jaeychoi.omnime.domain.schedule.team.respond.DismissTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.respond.RejoinTeamAnniversary;
import com.jaeychoi.omnime.domain.schedule.team.respond.ViewTeamScheduleResponses;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TimePolls;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.AdjustTimePollsToTeam;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.AdvanceTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.AdvanceTimePolls;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.AnswerTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.ApplyTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.CancelTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.ChangeTimePollDeadline;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.CloseTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.CreateTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.DecideTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.ListMyTimePollRequests;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.ListTeamTimePolls;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.RemindTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.RestoreTimePollAnswer;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.ViewTimePoll;
import com.jaeychoi.omnime.domain.schedule.usecase.CompleteScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.usecase.CreateSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.CreateSchedules;
import com.jaeychoi.omnime.domain.schedule.usecase.DeleteSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.GetSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.ListOverdueSchedules;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.usecase.ListSchedules;
import com.jaeychoi.omnime.domain.schedule.usecase.ListSchedulesInRange;
import com.jaeychoi.omnime.domain.schedule.usecase.PairExternalCalendars;
import com.jaeychoi.omnime.domain.schedule.usecase.SaveNewSchedules;
import com.jaeychoi.omnime.domain.schedule.usecase.SearchSchedules;
import com.jaeychoi.omnime.domain.schedule.usecase.SyncImportedSchedules;
import com.jaeychoi.omnime.domain.schedule.usecase.UncompleteScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.usecase.UpdateSchedule;
import com.jaeychoi.omnime.domain.support.SupportCases;
import com.jaeychoi.omnime.domain.support.decide.CaseRecipients;
import com.jaeychoi.omnime.domain.support.decide.DecideSupportCase;
import com.jaeychoi.omnime.domain.support.decide.Operators;
import com.jaeychoi.omnime.domain.support.intake.OpenSupportCase;
import com.jaeychoi.omnime.domain.support.investigate.CaseInvestigator;
import com.jaeychoi.omnime.domain.support.investigate.EvidenceCheck;
import com.jaeychoi.omnime.domain.support.investigate.InvestigateAlert;
import com.jaeychoi.omnime.domain.support.investigate.InvestigateSupportCase;
import com.jaeychoi.omnime.domain.support.investigate.LogArchive;
import com.jaeychoi.omnime.domain.support.ops.CaseDetails;
import com.jaeychoi.omnime.domain.support.ops.CaseViews;
import com.jaeychoi.omnime.domain.support.ops.HandleOpsInteraction;
import com.jaeychoi.omnime.domain.support.ops.OpsChannel;
import com.jaeychoi.omnime.domain.support.ops.OpsInteractionGateway;
import com.jaeychoi.omnime.domain.support.ops.PostSupportCase;
import com.jaeychoi.omnime.domain.support.reply.KnownNames;
import com.jaeychoi.omnime.domain.support.reply.ReplyGuard;
import com.jaeychoi.omnime.domain.support.reply.ReplyTemplates;
import com.jaeychoi.omnime.domain.support.reply.ReporterMessages;
import com.jaeychoi.omnime.domain.support.triage.AutoReplyPolicy;
import com.jaeychoi.omnime.domain.support.triage.CaseTriager;
import com.jaeychoi.omnime.domain.support.triage.TriageSettings;
import com.jaeychoi.omnime.domain.support.triage.TriageSupportCase;
import com.jaeychoi.omnime.domain.team.TeamAllowance;
import com.jaeychoi.omnime.domain.team.TeamAllowances;
import com.jaeychoi.omnime.domain.team.TeamEvents;
import com.jaeychoi.omnime.domain.team.TeamMember;
import com.jaeychoi.omnime.domain.team.TeamNotFoundException;
import com.jaeychoi.omnime.domain.team.Teams;
import com.jaeychoi.omnime.domain.team.block.BlockedPairTeams;
import com.jaeychoi.omnime.domain.team.integration.TeamIntegrations;
import com.jaeychoi.omnime.domain.team.invite.GetTeamInvite;
import com.jaeychoi.omnime.domain.team.invite.InviteBlocks;
import com.jaeychoi.omnime.domain.team.invite.InviteCodeAttempts;
import com.jaeychoi.omnime.domain.team.invite.InviteCodeDigest;
import com.jaeychoi.omnime.domain.team.invite.RenewTeamInvite;
import com.jaeychoi.omnime.domain.team.invite.RevokeTeamInvite;
import com.jaeychoi.omnime.domain.team.join.AcceptJoinRequest;
import com.jaeychoi.omnime.domain.team.join.CancelJoinRequest;
import com.jaeychoi.omnime.domain.team.join.DeclineJoinRequest;
import com.jaeychoi.omnime.domain.team.join.JoinTeam;
import com.jaeychoi.omnime.domain.team.join.ListJoinRequests;
import com.jaeychoi.omnime.domain.team.join.ResolveTeamInvite;
import com.jaeychoi.omnime.domain.team.lifecycle.AdvanceTeamLifecycle;
import com.jaeychoi.omnime.domain.team.manage.CreateTeam;
import com.jaeychoi.omnime.domain.team.manage.DeleteTeam;
import com.jaeychoi.omnime.domain.team.manage.EditTeam;
import com.jaeychoi.omnime.domain.team.manage.KickTeamMember;
import com.jaeychoi.omnime.domain.team.manage.LeaveTeam;
import com.jaeychoi.omnime.domain.team.manage.ListTeamMembers;
import com.jaeychoi.omnime.domain.team.manage.PreviewLeaveTeam;
import com.jaeychoi.omnime.domain.team.manage.RestoreTeam;
import com.jaeychoi.omnime.domain.team.manage.TransferTeamOwnership;
import com.jaeychoi.omnime.domain.team.schedule.TeamSchedules;
import com.jaeychoi.omnime.domain.team.view.GetTeam;
import com.jaeychoi.omnime.domain.team.view.ListMyTeams;
import com.jaeychoi.omnime.domain.team.view.ListTeamsBlockingWithdrawal;
import com.jaeychoi.omnime.domain.team.view.TeamDetail;
import com.jaeychoi.omnime.domain.theme.ColorThemeRepository;
import com.jaeychoi.omnime.domain.theme.ListColorThemes;
import com.jaeychoi.omnime.domain.theme.manage.ColorThemeStore;
import com.jaeychoi.omnime.domain.theme.manage.ManageColorThemes;
import com.jaeychoi.omnime.domain.user.account.ChangeNickname;
import com.jaeychoi.omnime.domain.user.account.ChangeUserTimezone;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;
import com.jaeychoi.omnime.domain.user.account.NicknameGenerator;
import com.jaeychoi.omnime.domain.user.account.UserProvisioner;
import com.jaeychoi.omnime.domain.user.account.UserRepository;
import com.jaeychoi.omnime.domain.user.account.WithdrawUser;
import com.jaeychoi.omnime.domain.user.account.WithdrawalBlocker;
import com.jaeychoi.omnime.domain.user.account.WithdrawalTeardown;
import com.jaeychoi.omnime.domain.user.auth.port.RefreshTokenStore;
import com.jaeychoi.omnime.domain.user.auth.port.SignupTokenService;
import com.jaeychoi.omnime.domain.user.auth.port.SocialIdTokenVerifier;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;
import com.jaeychoi.omnime.domain.user.auth.usecase.RefreshAccessToken;
import com.jaeychoi.omnime.domain.user.auth.usecase.SignInWithSocialIdToken;
import com.jaeychoi.omnime.domain.user.auth.usecase.SignUpWithSignupToken;
import com.jaeychoi.omnime.domain.user.auth.usecase.TokenPairIssuer;
import com.jaeychoi.omnime.domain.user.automation.AutomationSettingsRepository;
import com.jaeychoi.omnime.domain.user.automation.AutomationSettingsWithdrawalTeardown;
import com.jaeychoi.omnime.domain.user.automation.GetAutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.UpdateAutomationSettings;
import com.jaeychoi.omnime.domain.user.consent.ConsentType;
import com.jaeychoi.omnime.domain.user.consent.GetConsents;
import com.jaeychoi.omnime.domain.user.consent.PolicyVersionResolver;
import com.jaeychoi.omnime.domain.user.consent.RecordConsents;
import com.jaeychoi.omnime.domain.user.consent.UserConsentRepository;
import com.jaeychoi.omnime.domain.user.notification.GetNotificationSettings;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettingsRepository;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettingsWithdrawalTeardown;
import com.jaeychoi.omnime.domain.user.notification.UpdateNotificationSettings;
import com.jaeychoi.omnime.domain.user.suspension.AccountStanding;
import com.jaeychoi.omnime.domain.user.suspension.UserSuspensions;
import com.jaeychoi.omnime.infrastructure.ai.AiProperties;
import com.jaeychoi.omnime.infrastructure.push.PushProperties;
import com.jaeychoi.omnime.support.common.AfterCommit;
import com.jaeychoi.omnime.support.common.QuotaPeriods;
import com.jaeychoi.omnime.support.common.UserLimit;

@Configuration
@EnableConfigurationProperties({
    PlanProperties.class,
    BillingProperties.class,
    SharingProperties.class,
    TeamProperties.class,
    RosterProperties.class,
    SupportProperties.class,
    ShiftOvertimeProperties.class
})
public class DomainConfig {

    /** 요금제마다의 상한. 설정이 모든 요금제의 값을 갖고 있지 않으면 기동에서 멈춘다. */
    @Bean
    PlanCatalog planCatalog(PlanProperties plans) {
        return plans.toCatalog();
    }

    /** 누가 어느 요금제인지 정하는 유일한 자리. 상한을 막는 빈들과 앱에 알려 주는 자리가 모두 이것을 본다. */
    @Bean
    ResolveUserPlan resolveUserPlan(
            PlanCatalog planCatalog,
            StorePurchaseRepository storePurchases,
            SubscriptionStateRepository subscriptionStates,
            EntitlementGrantRepository entitlementGrants,
            BillingProperties billing) {
        return new ResolveUserPlan(
                planCatalog,
                storePurchases,
                subscriptionStates,
                entitlementGrants,
                billing.refundPolicy(),
                Clock.systemUTC());
    }

    /** 파는 상품. 비어 있으면 앱은 결제 화면을 그리지 않는다. */
    @Bean
    ProductCatalog productCatalog(BillingProperties billing) {
        return billing.toCatalog();
    }

    /** 권한은 이것을 지나야만 생긴다. 앱이 "샀다"고 말하는 것만으로는 아무것도 바뀌지 않는다. */
    @Bean
    RecordStorePurchase recordStorePurchase(
            StoreTransactionVerifier storeTransactionVerifier,
            ProductCatalog productCatalog,
            StorePurchaseRepository storePurchases) {
        return new RecordStorePurchase(storeTransactionVerifier, productCatalog, storePurchases, Clock.systemUTC());
    }

    @Bean
    GrantEntitlement grantEntitlement(EntitlementGrantRepository entitlementGrants) {
        return new GrantEntitlement(entitlementGrants, Clock.systemUTC());
    }

    /** {@code domain:admin}은 권한을 알지 못한다. 실제로 주고 거두는 일은 여기서 billing 쪽에 엮는다. */
    @Bean
    UserEntitlementGrants userEntitlementGrants(
            GrantEntitlement grantEntitlement, EntitlementGrantRepository entitlementGrants) {
        return new AdminEntitlementGrants(grantEntitlement, entitlementGrants, Clock.systemUTC());
    }

    @Bean
    GrantUserEntitlement grantUserEntitlement(
            UserEntitlementGrants userEntitlementGrants, RecordAdminAction recordAdminAction) {
        return new GrantUserEntitlement(userEntitlementGrants, recordAdminAction);
    }

    @Bean
    RevokeUserEntitlement revokeUserEntitlement(
            UserEntitlementGrants userEntitlementGrants, RecordAdminAction recordAdminAction) {
        return new RevokeUserEntitlement(userEntitlementGrants, recordAdminAction);
    }

    @Bean
    GetUserBillingOverview getUserBillingOverview(
            ResolveUserPlan resolveUserPlan,
            StorePurchaseRepository storePurchases,
            SubscriptionStateRepository subscriptionStates,
            EntitlementGrantRepository entitlementGrants,
            StoreNotificationLog storeNotificationLog) {
        return new GetUserBillingOverview(
                resolveUserPlan, storePurchases, subscriptionStates, entitlementGrants, storeNotificationLog);
    }

    /** 앱이 꺼져 있어도 구독이 바뀌는 길. 갱신·만료·환불·결제 실패 유예가 여기로 온다. */
    @Bean
    HandleStoreNotification handleStoreNotification(
            StoreNotificationVerifier storeNotificationVerifier,
            StoreNotificationLog storeNotificationLog,
            RecordStorePurchase recordStorePurchase,
            StorePurchaseRepository storePurchases,
            SubscriptionStateRepository subscriptionStates) {
        return new HandleStoreNotification(
                storeNotificationVerifier,
                storeNotificationLog,
                recordStorePurchase,
                storePurchases,
                subscriptionStates,
                Clock.systemUTC());
    }

    @Bean
    ScheduleInterpretationService scheduleInterpretationService(
            ScheduleProposalRepository proposals,
            ProposalReviewPolicy reviewPolicy,
            ConfirmedScheduleCreator confirmedSchedules,
            ConfirmedScheduleMutator confirmedScheduleMutations,
            CheckFixedScheduleTarget checkFixedScheduleTarget,
            DetectDuplicateSchedule detectDuplicateSchedule,
            UserTimezoneResolver interpretationTimezones,
            ScheduleStepsLookup scheduleStepsLookup,
            @Value("${interpretation.max-events}") int maxEvents,
            CancelledSchedules cancelledSchedules,
            UndoWindow undoWindow,
            RecommendCategory recommendCategory,
            ScheduleCategoryRepository scheduleCategories,
            ItineraryCourses itineraryCourses,
            ResolveScheduleAccess resolveScheduleAccess,
            GetSchedule getSchedule,
            ScheduleOccurrenceOverrides occurrenceOverrides,
            ProposalChangePreview proposalChangePreview,
            TeamDuplicateLookup teamDuplicateLookup,
            AskedTeamMembers askedTeamMembers,
            EditedSteps editedSteps) {
        return new ScheduleInterpretationService(
                proposals,
                reviewPolicy,
                confirmedSchedules,
                confirmedScheduleMutations,
                checkFixedScheduleTarget,
                detectDuplicateSchedule,
                interpretationTimezones,
                scheduleStepsLookup,
                maxEvents,
                Clock.systemUTC(),
                cancelledSchedules,
                undoWindow,
                new ProposalCategoryNames(recommendCategory),
                // 새 일정을 자동으로 넣을 종류 — 그 성격의 종류가 꼭 하나일 때만.
                new SoleCategoryIds(scheduleCategories),
                itineraryCourses,
                // 정해진 대상에서 변경이 애매한지 — 반영과 같은 계산(미리 보기)으로 본다.
                new ProposalChangeCheck(
                        resolveScheduleAccess,
                        getSchedule,
                        occurrenceOverrides,
                        interpretationTimezones,
                        proposalChangePreview),
                // 모임 연동에서 온 요청 — 중복은 그 모임의 모임 일정과 견준다. 모임 일정은 멤버가 확인해 만든다.
                teamDuplicateLookup,
                // 고른 모임의 멤버 — 모임 일정에 부를 이름을 사람에 맞춘다.
                askedTeamMembers,
                // 자동으로 고친 하위 작업도 되돌릴 수 있게 잠근 채로 앞뒤를 남긴다.
                editedSteps);
    }

    /** 참여 답이 고를 요청 — 일정 도메인의 목록을 해석이 쓰는 모양으로 옮긴다. 이름을 모르는 모임은 빈 글. */
    @Bean
    OpenInvites openInvites(ListAnswerableInvites listAnswerableInvites) {
        return userId -> listAnswerableInvites.list(userId).stream()
                .map(found -> new OpenInvites.Invite(
                        found.schedule().id(),
                        found.schedule().title(),
                        found.schedule().startAt(),
                        found.schedule().allDay(),
                        found.team().teamId(),
                        found.team().name() == null ? "" : found.team().name(),
                        found.team().color()))
                .toList();
    }

    /**
     * AI 대화에서 고른 모임의 멤버(나와 차단 사이는 빼고). 모임 일정 만들기가 같은 사람들을 빼므로 여기서도 고를 수 없다. 이름은 멤버 목록과
     * 같은 별명이다. 그 사이 보이지 않게 된 모임은 빈 목록 — 받아들일 때 모임 일정 만들기가 404로 막는다.
     */
    @Bean
    AskedTeamMembers askedTeamMembers(
            ListTeamMembers listTeamMembers, ScheduleMembers scheduleMembers, BlockedPeople blockedPeople) {
        return (userId, teamId) -> {
            List<TeamMember> members;
            try {
                members = listTeamMembers.list(userId, teamId);
            } catch (TeamNotFoundException hidden) {
                return List.of();
            }
            Set<UUID> blocked = blockedPeople.of(userId);
            List<UUID> others = members.stream()
                    .map(TeamMember::userId)
                    .filter(member -> !member.equals(userId) && !blocked.contains(member))
                    .toList();
            Map<UUID, String> names = scheduleMembers.nicknamesOf(others);
            return others.stream()
                    .filter(member -> names.get(member) != null)
                    .map(member -> new AskedTeamMembers.Member(member, names.get(member)))
                    .toList();
        };
    }

    /** 모임 연동의 재공지 — 개인 중복 보기와 같은 창으로 그 모임의 모임 일정에서 찾는다. */
    @Bean
    TeamDuplicateLookup teamDuplicateLookup(
            TeamScheduleQueries teamScheduleQueries,
            @Value("${interpretation.duplicate-detection.window}") Duration window) {
        return new TeamScheduleDuplicates(teamScheduleQueries, window);
    }

    /**
     * 대화의 보기("10월 6일 일정 뭐 있어?")가 보는 달력. 앱의 달력 회차 목록과 같은 유스케이스·같은 저장소(함께하는 일정 포함)로
     * 읽고, 기간의 상한만 보기의 것이다.
     */
    @Bean
    CalendarViewLookup calendarViewLookup(
            ScheduleRepository schedules,
            JoinedScheduleQueries joined,
            ScheduleMembers scheduleMembers,
            ScheduleOccurrenceOverrides occurrenceOverrides,
            ScheduleCategoryRepository categories,
            ScheduleCompletions scheduleCompletions,
            UserTimezoneResolver interpretationTimezones) {
        return new ScheduleCalendarViewLookup(
                new ListScheduleOccurrences(
                        withJoined(schedules, joined, scheduleMembers),
                        occurrenceOverrides,
                        ScheduleCalendarViewLookup.MAX_RANGE_DAYS),
                schedules,
                scheduleMembers,
                joined,
                occurrenceOverrides,
                categories,
                scheduleCompletions,
                interpretationTimezones);
    }

    /**
     * 같은 방에 같은 공지가 두 번 올라온 것을 알아본다. 창과 상한이 설정인 이유는 대상 판정의
     * 임계값과 같다 — 실제로 흐르는 대화를 보고서야 알 수 있는 값이라 배포 없이 움직여야 한다.
     */
    @Bean
    DetectDuplicateSchedule detectDuplicateSchedule(
            ScheduleTargetFinder scheduleTargetFinder,
            @Value("${interpretation.duplicate-detection.window}") Duration window,
            @Value("${interpretation.duplicate-detection.fetch-limit}") int fetchLimit) {
        return new DetectDuplicateSchedule(window, scheduleTargetFinder, fetchLimit);
    }

    /**
     * {@code domain:interpretation}과 {@code domain:user}를 엮는 지점 하나 더. 지시문에 싣는 기준
     * 시각을 이 시간대에서 만든다 — 서버 시간대로 만들면 자정 근처의 "오늘"이 사용자와 하루 어긋난다.
     */
    @Bean
    UserTimezoneResolver interpretationTimezones(GetUserProfile getUserProfile) {
        return userId -> getUserProfile.byId(userId).user().timezone();
    }

    /**
     * 모델을 새로 부르는 자리가 하나가 아니다. 검사를 값으로 빼 두면 새 경로가 생겨도 이 빈을 받는
     * 것으로 드러난다 — 재시도가 상한을 지나치던 것이 그것을 빠뜨려서였다.
     */
    @Bean
    InterpretationQuota interpretationQuota(
            InterpretationJobRepository jobs,
            QuotaPeriods quotaPeriods,
            ResolveUserPlan plans,
            PlanProperties planProperties,
            @Value("${ai.budget.enforced}") boolean budgetEnforced,
            @Value("${ai.budget.krw-per-usd}") BigDecimal krwPerUsd,
            @Value("${ai.budget.worst-request-usd}") BigDecimal worstRequestUsd,
            @Value("${ai.budget.unreported-input-usd-per-million}") BigDecimal unreportedInputPerMillion,
            @Value("${ai.budget.unreported-output-usd-per-million}") BigDecimal unreportedOutputPerMillion) {
        BigDecimal million = BigDecimal.valueOf(1_000_000);
        BigDecimal inputPerToken = unreportedInputPerMillion.divide(million);
        BigDecimal outputPerToken = unreportedOutputPerMillion.divide(million);
        // 예산은 원으로 정하고 장부는 달러로 적는다. 나눗셈을 여기서 한 번 한다.
        AiCostBudgets budgets = userId -> new AiCostBudget(
                budgetEnforced,
                BigDecimal.valueOf(planProperties.monthlyAiBudgetKrw(
                                plans.of(userId).plan()))
                        .divide(krwPerUsd, 8, RoundingMode.DOWN),
                worstRequestUsd,
                inputPerToken,
                outputPerToken);
        return new InterpretationQuota(
                jobs,
                quotaPeriods,
                (UserLimit) userId -> plans.of(userId).limits().monthlyInterpretations(),
                budgets);
    }

    /**
     * 한도를 세는 구간. 지금은 모두가 달력의 달을 본다.
     *
     * <p>구독이 들어오면 <b>이 빈 하나만</b> 결제일에 걸린 구현으로 바뀐다. 세는 쿼리도 화면도
     * 그대로다 — 15일에 결제한 사람은 그 순간부터 새 구간이 열리고, 카운터를 옮기는 코드 없이
     * 한도가 다시 찬다.
     *
     * <p>관리자가 초기화하면 구간의 시작만 그 시각으로 당겨진다. 감싸는 자리가 여기 하나라 상한 판정과
     * 앱의 사용량 화면이 같은 구간을 본다.
     */
    @Bean
    QuotaPeriods quotaPeriods(
            UserTimezoneResolver interpretationTimezones,
            com.jaeychoi.omnime.domain.interpretation.job.QuotaResetRepository quotaResets) {
        return new com.jaeychoi.omnime.domain.interpretation.job.ResettableQuotaPeriods(
                new CalendarMonthQuotaPeriods(interpretationTimezones, Clock.systemUTC()), quotaResets);
    }

    @Bean
    EnqueueInterpretation enqueueInterpretation(
            InterpretationJobRepository jobs,
            InterpretationJobQueue queue,
            AfterCommit afterCommit,
            InterpretationQuota interpretationQuota,
            InterpretationTextLimit interpretationTextLimit) {
        return new EnqueueInterpretation(
                jobs, queue, afterCommit, interpretationQuota, interpretationTextLimit, Clock.systemUTC());
    }

    /**
     * AI 대화의 기다리는 묶음을 올려 보낸다. 대화 요청이 끝나는 자리(워커의 마무리, 스윕의 고정)와 복구 스윕이 부른다.
     */
    @Bean
    PromoteWaitingBundle promoteWaitingBundle(
            InterpretationJobRepository jobs, InterpretationJobQueue queue, AfterCommit afterCommit) {
        return new PromoteWaitingBundle(jobs, queue, afterCommit, Clock.systemUTC());
    }

    /** AI 요청 한 번의 글자 수(적은 글 + 고른 메모)는 보낸 사람의 요금제로 잰다. */
    @Bean
    InterpretationTextLimit interpretationTextLimit(ResolveUserPlan plans) {
        return new InterpretationTextLimit(
                (UserLimit) userId -> plans.of(userId).limits().maxInterpretationTextLength());
    }

    /**
     * 메모장과 해석을 엮는 자리. 메모를 빼는 것과 요청을 남기는 것을 한 트랜잭션에 묶는다 — 요청 저장이 실패하면 메모가
     * 메모장에 그대로 남는다.
     */
    /** [남은 일정 찾기] — 사진 확인은 실행할 때와 같은 풀이(내 것이고 올리기를 마친 것)다. */
    @Bean
    ContinueInterpretation continueInterpretation(
            InterpretationJobRepository jobs,
            EnqueueInterpretation enqueueInterpretation,
            InterpretationImageResolver images,
            PlatformTransactionManager transactionManager) {
        return new ContinueInterpretation(
                jobs, enqueueInterpretation, images, new TransactionTemplate(transactionManager));
    }

    @Bean
    SubmitInterpretation submitInterpretation(
            TakeMemos takeMemos,
            EnqueueInterpretation enqueueInterpretation,
            InterpretationTextLimit interpretationTextLimit,
            PlatformTransactionManager transactionManager,
            ViewSchedule viewSchedule,
            TeamProposalDecisions teamProposalDecisions) {
        return new SubmitInterpretation(
                takeMemos,
                enqueueInterpretation,
                interpretationTextLimit,
                new TransactionTemplate(transactionManager),
                (userId, mentions) -> mentions.forEach(mention -> {
                    // 고른 일정은 앱의 일정 상세와 같은 검사로, 모임은 내가 멤버인 진행 중인 모임인지로 본다(AI 탭 모임 목록과 같은 기준).
                    if (mention.kind() == MessageMention.Kind.SCHEDULE) {
                        viewSchedule.view(userId, mention.id());
                    } else if (!teamProposalDecisions.activeTeamsOf(userId).containsKey(mention.id())) {
                        throw new TeamNotFoundException(mention.id());
                    }
                }));
    }

    /**
     * 한도를 다 써서 붙잡아 둔 요청. <b>스스로 풀리지 않는다</b> — 달이 바뀌어도 사용자가 눌러야
     * 움직인다. 저절로 돌면 새 달의 한도가 앱을 열기도 전에 줄어 있다.
     */
    @Bean
    HeldInterpretations heldInterpretations(
            InterpretationJobRepository jobs,
            InterpretationQuota interpretationQuota,
            InterpretationJobQueue queue,
            AfterCommit afterCommit,
            Clock clock) {
        return new HeldInterpretations(jobs, interpretationQuota, queue, afterCommit, clock);
    }

    @Bean
    GetInterpretationJob getInterpretationJob(InterpretationJobRepository jobs) {
        return new GetInterpretationJob(jobs);
    }

    /**
     * {@code domain:interpretation}과 {@code domain:asset}을 엮는 유일한 지점.
     *
     * <p>잡은 만료되는 주소가 아니라 객체 키를 들고 있고, 읽기 주소는 해석 직전인 여기서 발급된다.
     *
     * <p><b>객체 키로 자산 행을 찾아 소유자를 확인한다.</b> 예전에는 키를 그대로 서명해 넘겨서, 남의
     * 객체 키를 요청 본문에 적어 보내면 그 사진이 해석되고 내용이 제안으로 되돌아왔다. 자산 행을
     * 거치면 소유 확인이 공짜로 따라오고, 덤으로 그 자산의 id를 알게 되어 만들어진 제안에 근거로
     * 붙일 수 있다 — 키만으로는 무엇을 보고 만든 제안인지 남길 방법이 없었다.
     *
     * <p>가시성은 자산 타입이 정한다. 클라이언트가 고르지 않는다.
     */
    @Bean
    InterpretationImageResolver interpretationImageResolver(AssetRepository assets, AssetStorage assetStorage) {
        // 내 것이고 올리기를 마친 것만 — 앱은 올린 뒤 완료를 알리고 나서 해석을 보낸다. 완료를 알리지 않은 자리는 아직 사진이
        // 아니다(G7).
        return (userId, objectKeys) -> objectKeys.stream()
                .map(objectKey -> assets.findByObjectKeyAndUserId(objectKey, userId)
                        .filter(asset -> asset.status() == AssetStatus.UPLOADED)
                        .orElseThrow(AssetNotFoundException::byObjectKey))
                .map(asset -> new InterpretationImage(
                        asset.id(),
                        assetStorage
                                .presignedRead(asset.objectKey(), asset.type().visibility())
                                .url()))
                .toList();
    }

    /** 분석 에이전트가 쓰는 글·제안 — 규칙은 위 분석 길과 한 벌이다(같은 일정 읽기·같은 지시문 종류 단락·같은 옮기기). */
    @Bean
    AgentAnalysis agentAnalysis(
            ScheduleInterpretationService scheduleInterpretationService,
            UserTimezoneResolver interpretationTimezones,
            ViewSchedule viewSchedule,
            ScheduleCategoryRepository categories,
            ListScheduleSteps listScheduleSteps,
            ResolveUserPlan plans,
            @Value("${interpretation.max-events}") int maxEvents,
            @Value("${interpretation.max-steps}") int maxSteps,
            @Value("${interpretation.max-course-stops}") int maxCourseStops,
            PromptRegistry promptRegistry,
            ItineraryCourses itineraryCourses,
            TeamScheduleRecords teamScheduleRecords,
            ScheduleMembers scheduleMembers,
            AvailableTeams availableTeams) {
        return new AgentAnalysis(
                new ProposalAnalyzedSchedules(
                        viewSchedule,
                        categories,
                        listScheduleSteps,
                        new PlanScheduleStepLimit(plans),
                        itineraryCourses,
                        teamScheduleRecords,
                        scheduleMembers),
                scheduleInterpretationService,
                interpretationTimezones,
                promptRegistry,
                maxEvents,
                maxSteps,
                maxCourseStops,
                availableTeams);
    }

    /** 분석 요청을 받는 자리. 일정의 자리·메모 한도·해석 잡을 엮는다. */
    @Bean
    SubmitScheduleAnalysis submitScheduleAnalysis(
            ViewSchedule viewSchedule, ScheduleNotes scheduleNotes, EnqueueInterpretation enqueueInterpretation) {
        return new SubmitScheduleAnalysis(viewSchedule, scheduleNotes, enqueueInterpretation);
    }

    /**
     * {@code domain:interpretation}과 {@code domain:asset}을 엮는 또 하나의 지점 — 이쪽은 읽는 방향이다.
     * 제안은 자산 id만 들고 있고, 보여 줄 메타데이터는 자산 쪽에 있다.
     */
    @Bean
    InterpretationProvenanceLookup interpretationProvenanceLookup(
            ScheduleProposalRepository proposals, AssetRepository assets) {
        return new InterpretationProvenanceLookup(proposals, assets);
    }

    /** 요청을 에이전트가 답한다 — AI 대화·분석·메신저 묶음. */
    @Bean
    AssistantTurns assistantTurns(
            AnswerTurn answerTurn,
            ScheduleProposalRepository scheduleProposalRepository,
            UserTimezoneResolver interpretationTimezones,
            AgentAnalysis agentAnalysis,
            RoomRelevance roomRelevance,
            ClaimRoomBundles claimRoomBundles,
            InterpretationImageResolver images,
            InterpretationJobRepository jobs) {
        return new AgentInterpretationTurns(
                answerTurn,
                scheduleProposalRepository,
                interpretationTimezones,
                agentAnalysis,
                roomRelevance,
                new RoomBundleContextLookup(claimRoomBundles),
                images,
                jobs);
    }

    /** AI 대화에서 고른 모임은 내가 멤버인 진행 중인 모임일 때만 모임 일정이 된다 — AI 탭의 모임 제안 목록과 같은 기준이다. 에이전트의 모임 일정 도구도 같다. */
    @Bean
    AvailableTeams availableTeams(TeamProposalDecisions teamProposalDecisions) {
        return (userId, teamIds) -> {
            var active = teamProposalDecisions.activeTeamsOf(userId).keySet();
            return teamIds.stream().filter(active::contains).toList();
        };
    }

    @Bean
    RunInterpretationJob runInterpretationJob(
            InterpretationJobRepository jobs,
            InterpretationJobQueue queue,
            InterpretationEventPublisher events,
            SupersedeRetriedProposals supersedeRetriedProposals,
            @Value("${omnime.worker.max-attempts}") int maxAttempts,
            PromoteWaitingBundle promoteWaitingBundle,
            RecommendProposalCategories recommendProposalCategories,
            AssistantTurns assistantTurns,
            JobAnswers jobAnswers) {
        return new RunInterpretationJob(
                jobs,
                queue,
                events,
                supersedeRetriedProposals,
                maxAttempts,
                Clock.systemUTC(),
                promoteWaitingBundle,
                recommendProposalCategories,
                assistantTurns,
                jobAnswers);
    }

    /**
     * 메신저 방 묶음이 일정 얘기인가(Jev) — 아니라고 확신하면 메신저 에이전트를 부르지 않는다. 문턱의 근거는
     * {@code interpretation.route.room-drop-below}에 적었다.
     */
    @Bean
    RoomRelevance roomRelevance(
            DecisionGateway decisionGateway,
            AiUsageLedger aiUsageLedger,
            PromptRegistry promptRegistry,
            @Value("${interpretation.route.room-drop-below}") double roomDropBelow) {
        return new RoomRelevance(
                new RecordingDecisionGateway(decisionGateway, aiUsageLedger, Clock.systemUTC()),
                promptRegistry,
                roomDropBelow);
    }

    /**
     * 새 일정 제안의 사용자 종류 추천 — 제안이 만들어질 때 보기 고르기 모델에게 한 번 묻고 적어 둔다(2026-10-16). 장부는 해석과 같은 곳이다.
     */
    @Bean
    RecommendProposalCategories recommendProposalCategories(
            ScheduleCategoryRepository scheduleCategories,
            DecisionGateway decisionGateway,
            AiUsageLedger aiUsageLedger,
            PromptRegistry promptRegistry,
            RecommendedCategories recommendedCategories,
            @Value("${interpretation.category-recommendation.min-confidence}") double minConfidence) {
        return new DecidedProposalCategories(
                scheduleCategories,
                new RecordingDecisionGateway(decisionGateway, aiUsageLedger, Clock.systemUTC()),
                promptRegistry,
                recommendedCategories,
                minConfidence,
                Clock.systemUTC());
    }

    /** 재시도가 결과를 낸 뒤에 원본의 옛 답을 거둔다. 제출 시점이 아닌 이유는 그 클래스에 적어 뒀다. */
    @Bean
    SupersedeRetriedProposals supersedeRetriedProposals(
            InterpretationJobRepository jobs, ScheduleProposalRepository proposals) {
        return new SupersedeRetriedProposals(jobs, proposals);
    }

    @Bean
    SweepInterpretationJobs sweepInterpretationJobs(
            InterpretationJobRepository jobs,
            InterpretationJobQueue queue,
            InterpretationEventPublisher events,
            @Value("${omnime.worker.pending-timeout}") Duration pendingTimeout,
            @Value("${omnime.worker.running-timeout}") Duration runningTimeout,
            @Value("${omnime.worker.job-deadline}") Duration jobDeadline,
            @Value("${omnime.worker.max-attempts}") int maxAttempts,
            @Value("${omnime.worker.batch-size}") int batchSize,
            PromoteWaitingBundle promoteWaitingBundle) {
        return new SweepInterpretationJobs(
                jobs,
                queue,
                events,
                pendingTimeout,
                runningTimeout,
                jobDeadline,
                maxAttempts,
                batchSize,
                Clock.systemUTC(),
                promoteWaitingBundle);
    }

    @Bean
    ListScheduleProposals listScheduleProposals(ScheduleProposalRepository proposals) {
        return new ListScheduleProposals(proposals);
    }

    @Bean
    ListRequestProposals listRequestProposals(InterpretationJobRepository jobs, ScheduleProposalRepository proposals) {
        return new ListRequestProposals(jobs, proposals);
    }

    @Bean
    RetryInterpretationJob retryInterpretationJob(
            InterpretationJobRepository jobs,
            InterpretationJobQueue queue,
            AfterCommit afterCommit,
            InterpretationQuota interpretationQuota) {
        return new RetryInterpretationJob(jobs, queue, afterCommit, interpretationQuota, Clock.systemUTC());
    }

    @Bean
    ListInterpretationHistory listInterpretationHistory(
            InterpretationJobRepository jobs, ScheduleProposalRepository proposals) {
        return new ListInterpretationHistory(jobs, proposals);
    }

    @Bean
    ListAiConversation listAiConversation(
            InterpretationJobRepository jobs,
            ListRequestProposals listRequestProposals,
            InterpretationQuota interpretationQuota,
            UserTimezoneResolver interpretationTimezones,
            CalendarViewRepository calendarViews,
            CalendarViewLookup calendarViewLookup,
            ScheduleProposalRepository proposals) {
        return new ListAiConversation(
                jobs,
                listRequestProposals,
                interpretationQuota,
                interpretationTimezones,
                Clock.systemUTC(),
                new ListRequestViews(calendarViews, calendarViewLookup),
                proposals);
    }

    /** 보기 답의 "더 보기" — 그 답의 조건을 다시 적용해 맞은 것 전부를 페이지로. */
    @Bean
    ListViewMatches listViewMatches(
            InterpretationJobRepository jobs,
            CalendarViewRepository calendarViews,
            CalendarViewLookup calendarViewLookup,
            UserTimezoneResolver interpretationTimezones) {
        return new ListViewMatches(jobs, calendarViews, calendarViewLookup, interpretationTimezones, Clock.systemUTC());
    }

    /** AI 대화의 분석 턴이 가리키는 일정의 지금 제목. 소유한 일정과 함께하는 일정을 부른 사람의 모습으로 읽는다. */
    @Bean
    AnalyzedScheduleViews analyzedScheduleViews(
            ScheduleRepository schedules, ScheduleMembers scheduleMembers, JoinedScheduleQueries joined) {
        return new AnalyzedScheduleViews(schedules, scheduleMembers, joined);
    }

    @Bean
    GetInterpretationHistoryEntry getInterpretationHistoryEntry(
            InterpretationJobRepository jobs, ScheduleProposalRepository proposals) {
        return new GetInterpretationHistoryEntry(jobs, proposals);
    }

    @Bean
    AcceptScheduleProposal acceptScheduleProposal(
            ScheduleProposalRepository proposals,
            ScheduleCategoryChecker scheduleCategories,
            ConfirmedScheduleCreator confirmedSchedules,
            ConfirmedScheduleMutator confirmedScheduleMutations,
            ScheduleStepsLookup scheduleStepsLookup,
            ChosenTargetLookup chosenTargetLookup,
            TargetTimesLookup targetTimesLookup,
            CancelledSchedules cancelledSchedules,
            UndoWindow undoWindow,
            ItineraryCourses itineraryCourses,
            EditedSteps editedSteps) {
        return new AcceptScheduleProposal(
                proposals,
                scheduleCategories,
                confirmedSchedules,
                confirmedScheduleMutations,
                scheduleStepsLookup,
                chosenTargetLookup,
                targetTimesLookup,
                cancelledSchedules,
                undoWindow,
                itineraryCourses,
                editedSteps);
    }

    /**
     * 제안으로 고칠 하위 작업의 앞뒤를 남기고 되돌린다(2026-10-29) — 그 일정의 하위 작업을 잠근 채로, 되돌리기는 그 뒤에 바뀌지 않았을
     * 때만.
     */
    @Bean
    EditedSteps editedSteps(
            ResolveScheduleAccess resolveScheduleAccess,
            ScheduleRepository schedules,
            ScheduleSteps scheduleSteps,
            ScheduleStepChecks scheduleStepChecks,
            ListScheduleSteps listScheduleSteps,
            ReplaceScheduleSteps replaceScheduleSteps,
            ScheduleOccurrenceOverrides occurrenceOverrides,
            UserTimezoneResolver interpretationTimezones,
            EditSharedSchedule editSharedSchedule,
            RecordScheduleEdit recordScheduleEdit,
            PlatformTransactionManager transactionManager) {
        return new ProposalEditedSteps(
                resolveScheduleAccess,
                schedules,
                scheduleSteps,
                scheduleStepChecks,
                listScheduleSteps,
                replaceScheduleSteps,
                occurrenceOverrides,
                interpretationTimezones,
                Clock.systemUTC(),
                editSharedSchedule,
                recordScheduleEdit,
                new TransactionTemplate(transactionManager));
    }

    /** 제안으로 지울 일정을 되돌릴 수 있게 적어 두고 되돌린다 — 일정째면 같은 id로 되살리고, 이번 회차만이면 그 회차를 돌려놓는다. */
    @Bean
    CancelledSchedules cancelledSchedules(
            ScheduleRepository schedules,
            DeletedSchedules deletedSchedules,
            ScheduleOccurrenceOverrides occurrenceOverrides,
            RestoreOccurrence restoreOccurrence,
            UserTimezoneResolver interpretationTimezones,
            TeamScheduleChanges teamScheduleChanges) {
        return new CancelledScheduleRecords(
                schedules,
                deletedSchedules,
                occurrenceOverrides,
                restoreOccurrence,
                interpretationTimezones,
                teamScheduleChanges);
    }

    /**
     * 제안으로 지운 일정을 되돌릴 수 있는 기한. 설정인 이유는 실제로 얼마나 늦게 되돌리는지를 보고서야 알 수 있는
     * 값이라서다. 반영할 때 기한을 정해 저장하므로 바꿔도 이미 반영된 제안의 기한은 그대로다.
     */
    @Bean
    UndoWindow undoWindow(@Value("${interpretation.undo-window}") Duration undoWindow) {
        return new UndoWindow(undoWindow, Clock.systemUTC());
    }

    @Bean
    UndoScheduleProposal undoScheduleProposal(
            ScheduleProposalRepository proposals, CancelledSchedules cancelledSchedules, EditedSteps editedSteps) {
        return new UndoScheduleProposal(proposals, cancelledSchedules, editedSteps, Clock.systemUTC());
    }

    /** 수락 전에 대상의 지금 시각을 찾을 때 시각과 견주려고 읽는다. */
    @Bean
    TargetTimesLookup targetTimesLookup(
            ScheduleRepository schedules,
            ScheduleOccurrenceOverrides occurrenceOverrides,
            UserTimezoneResolver interpretationTimezones,
            SharedTargetSchedules sharedTargetSchedules) {
        return new ScheduleTargetTimesLookup(
                schedules, occurrenceOverrides, interpretationTimezones, sharedTargetSchedules);
    }

    /** 사용자가 후보 밖에서 직접 고른 일정이 대상이 될 수 있는지(본인 것인지, 쓸 수 있는지, 할 일인지). */
    @Bean
    ChosenTargetLookup chosenTargetLookup(
            ScheduleRepository schedules,
            ScheduleCategoryRepository categories,
            SharedTargetSchedules sharedTargetSchedules,
            ScheduleMembers scheduleMembers) {
        return new ProposalChosenTargetLookup(
                schedules, categories, sharedTargetSchedules, scheduleMembers::ownerCategoryTypesOf);
    }

    /** 편집자로 함께하는 일정 — AI가 이름·때로 고칠 대상과, 수락할 때 다시 읽는 대상에 더한다(2026-09-28 결정). */
    @Bean
    SharedTargetSchedules sharedTargetSchedules(
            ScheduleMembers scheduleMembers, JoinedScheduleQueries joined, TeamScheduleRecords teamScheduleRecords) {
        return new MemberSharedTargetSchedules(scheduleMembers, joined, teamScheduleRecords);
    }

    /** 하위 작업 제안이 묻는 것(담을 곳·지금 목록·한도)을 카테고리·일정·요금제에서 읽는다. */
    @Bean
    ScheduleStepsLookup scheduleStepsLookup(
            ScheduleCategoryRepository categories,
            ListScheduleSteps listScheduleSteps,
            ResolveUserPlan plans,
            @Value("${schedule.steps.max-title-length}") int maxTitleLength,
            ScheduleRepository schedules,
            ScheduleMembers scheduleMembers,
            ScheduleOccurrenceOverrides occurrenceOverrides,
            UserTimezoneResolver interpretationTimezones) {
        return new ProposalScheduleStepsLookup(
                categories,
                listScheduleSteps,
                new PlanScheduleStepLimit(plans),
                maxTitleLength,
                schedules,
                scheduleMembers,
                occurrenceOverrides,
                interpretationTimezones,
                Clock.systemUTC());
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
    RecordAnalyticsEvents recordAnalyticsEvents(AnalyticsEventRepository analyticsEvents, Clock clock) {
        return new RecordAnalyticsEvents(analyticsEvents, clock);
    }

    @Bean
    RecordUserActivity recordUserActivity(UserActivityRepository userActivity, Clock clock) {
        return new RecordUserActivity(userActivity, clock);
    }

    /**
     * 살아 있는 계정인지 보는 필터. 인증 정보가 살아 있는 보안 체인 안쪽, 활성 기록보다 <b>앞</b>에 건다 —
     * 탈퇴한 사람의 요청이 "최근 활동"으로 남지 않게.
     */
    @Bean
    FilterRegistrationBean<ActiveAccountFilter> activeAccountFilter(AccountStanding accountStanding) {
        FilterRegistrationBean<ActiveAccountFilter> registration =
                new FilterRegistrationBean<>(new ActiveAccountFilter(accountStanding::of));
        registration.setOrder(SecurityProperties.DEFAULT_FILTER_ORDER + 2);
        return registration;
    }

    /**
     * 활성 기록 필터는 보안 체인 <b>안쪽</b>에 건다. 바깥에서는 인증 정보가 이미 비어 있다.
     * 살아 있는 계정인지 본 뒤(+2)다.
     */
    @Bean
    FilterRegistrationBean<UserActivityFilter> userActivityFilter(RecordUserActivity recordUserActivity) {
        FilterRegistrationBean<UserActivityFilter> registration =
                new FilterRegistrationBean<>(new UserActivityFilter(recordUserActivity));
        registration.setOrder(SecurityProperties.DEFAULT_FILTER_ORDER + 3);
        return registration;
    }

    @Bean
    KnownInputSourceKeys knownInputSourceKeys(IntegrationProviderRepository providers) {
        return new KnownInputSourceKeys(providers);
    }

    /** {@code domain:interpretation}과 {@code domain:schedule}을 엮는 유일한 지점. */
    @Bean
    ConfirmedScheduleCreator confirmedScheduleCreator(
            CreateSchedule createSchedule,
            GetUserProfile getUserProfile,
            ProposalOriginLookup proposalOrigins,
            ScheduleCategoryRepository categories,
            ReplaceScheduleSteps replaceScheduleSteps,
            CreateItinerary createItinerary,
            CourseStopLimits courseStopLimits,
            ResolveUserPlan plans) {
        return new ProposalScheduleCreator(
                createSchedule,
                getUserProfile,
                proposalOrigins,
                categories,
                replaceScheduleSteps,
                createItinerary,
                courseStopLimits,
                new PlanScheduleNotesLimit(plans));
    }

    /** {@link ConfirmedScheduleCreator}의 짝. 저쪽이 없던 일정을 만들고 이쪽이 있던 일정을 고치거나 지운다. */
    @Bean
    ConfirmedScheduleMutator confirmedScheduleMutator(
            GetSchedule getSchedule,
            UpdateSchedule updateSchedule,
            DeleteSchedule deleteSchedule,
            ListScheduleSteps listScheduleSteps,
            ReplaceScheduleSteps replaceScheduleSteps,
            ScheduleOccurrenceOverrides occurrenceOverrides,
            ReviseOccurrence reviseOccurrence,
            CancelOccurrence cancelOccurrence,
            UserTimezoneResolver interpretationTimezones,
            ResolveScheduleAccess resolveScheduleAccess,
            UpdateSharedSchedule updateSharedSchedule,
            EditSharedSchedule editSharedSchedule,
            ItineraryCourses itineraryCourses,
            ReviseCourse reviseCourse,
            CourseStopLimits courseStopLimits,
            TeamScheduleChanges teamScheduleChanges,
            RecordScheduleEdit recordScheduleEdit,
            AnswerTeamInvite answerTeamInvite,
            ScheduleNotes scheduleNotes,
            ChangeTeamScheduleType changeTeamScheduleType,
            ChangeParticipantsCanEdit changeParticipantsCanEdit,
            DeleteOrLeaveSchedule deleteOrLeaveSchedule,
            PlatformTransactionManager transactionManager) {
        return new ProposalScheduleMutator(
                getSchedule,
                updateSchedule,
                deleteSchedule,
                listScheduleSteps,
                replaceScheduleSteps,
                occurrenceOverrides,
                reviseOccurrence,
                cancelOccurrence,
                interpretationTimezones,
                Clock.systemUTC(),
                resolveScheduleAccess,
                updateSharedSchedule,
                editSharedSchedule,
                new ProposalCourseEditor(
                        resolveScheduleAccess,
                        itineraryCourses,
                        reviseCourse,
                        editSharedSchedule,
                        courseStopLimits,
                        new TransactionTemplate(transactionManager),
                        recordScheduleEdit),
                teamScheduleChanges,
                recordScheduleEdit,
                // AI 대화의 참여 답 — 모임 화면의 참여·불참과 같은 길.
                answerTeamInvite,
                // 설정 중 일정 수정 밖의 길 — 메모 한도, 모임 일정의 성격·참여자 편집(앱과 같은 유스케이스).
                new ProposalSettingWriter(scheduleNotes, changeTeamScheduleType, changeParticipantsCanEdit),
                // 취소의 삭제는 앱의 삭제와 같은 길 — 모임 일정이면 참여자에게 "일정이 삭제됐어요"가 간다.
                deleteOrLeaveSchedule);
    }

    /** 코스 고치기 제안이 묻는 여정과 코스. 함께 편집하는 여정도 든다. */
    @Bean
    ItineraryCourses itineraryCourses(
            ScheduleRepository schedules,
            ScheduleMembers scheduleMembers,
            ItineraryCategories itineraryCategories,
            CourseStops courseStops,
            TeamScheduleRecords teamScheduleRecords) {
        return new ProposalItineraryCourses(
                schedules, scheduleMembers, itineraryCategories, courseStops, teamScheduleRecords);
    }

    @Bean
    ScheduleTargetFinder scheduleTargetFinder(
            ScheduleRepository schedules,
            ScheduleCategoryRepository categories,
            ScheduleCompletions scheduleCompletions,
            UserTimezoneResolver interpretationTimezones,
            ScheduleOccurrenceOverrides occurrenceOverrides,
            ResolveScheduleAccess resolveScheduleAccess,
            SharedTargetSchedules sharedTargetSchedules,
            ScheduleMembers scheduleMembers,
            TeamScheduleRecords teamScheduleRecords) {
        return new ReferenceScheduleTargetFinder(
                schedules,
                categories,
                scheduleCompletions,
                interpretationTimezones,
                Clock.systemUTC(),
                occurrenceOverrides,
                resolveScheduleAccess,
                sharedTargetSchedules,
                scheduleMembers::ownerCategoryTypesOf,
                userId -> teamScheduleRecords.ownedOfTypes(userId, java.util.Set.of(TeamCategoryType.TODO)),
                // 함께하는 사람이 있는 일정은 고치거나 지우는 일이 그 사람들에게도 닿는다 — 자동으로 반영하지 않는다.
                scheduleId -> !scheduleMembers.membersOf(scheduleId).isEmpty());
    }

    /** 에이전트·분석이 정해 둔 대상을 이 사람이 고칠 수 있는지 본다. 찾지 않는다. */
    @Bean
    CheckFixedScheduleTarget checkFixedScheduleTarget(ScheduleTargetFinder scheduleTargetFinder) {
        return new CheckFixedScheduleTarget(scheduleTargetFinder);
    }

    @Bean
    ProposalTargetCandidateLookup proposalTargetCandidateLookup(
            ScheduleRepository schedules,
            ScheduleMembers scheduleMembers,
            ScheduleCategoryRepository categories,
            ScheduleCompletions scheduleCompletions,
            UserTimezoneResolver interpretationTimezones,
            ScheduleOccurrenceOverrides occurrenceOverrides,
            ProposalChangePreview proposalChangePreview) {
        return new ProposalTargetCandidateLookup(
                schedules,
                scheduleMembers,
                categories,
                scheduleCompletions,
                interpretationTimezones,
                Clock.systemUTC(),
                occurrenceOverrides,
                proposalChangePreview);
    }

    /** 변경 제안이 대상마다 무엇을 남길지 — 반영과 같은 계산(여정 접기 포함)으로 저장하지 않고 센다. */
    @Bean
    ProposalChangePreview proposalChangePreview(ItineraryCategories itineraries) {
        return new ProposalChangePreview(itineraries);
    }

    @Bean
    ProposalOriginLookup proposalOriginLookup(
            InterpretationJobRepository jobs,
            ScheduleProposalRepository proposals,
            ReceivedMessageRepository receivedMessages,
            IntegrationRoomRepository rooms) {
        return new ProposalOriginLookup(jobs, proposals, receivedMessages, rooms);
    }

    /**
     * {@code domain:category}를 다른 도메인과 엮는 유일한 지점. 제안 수락 경로와 일정 CRUD 경로가
     * 각자 포트를 두고 여기서 같은 구현 하나를 받는다 — 이유는 그 클래스에 적어 뒀다.
     */
    @Bean
    OwnedScheduleCategoryChecker ownedScheduleCategoryChecker(ScheduleCategoryRepository categories) {
        return new OwnedScheduleCategoryChecker(categories);
    }

    @Bean
    GetUserProfile getUserProfile(UserRepository users) {
        return new GetUserProfile(users);
    }

    @Bean
    ChangeNickname changeNickname(UserRepository users) {
        return new ChangeNickname(users);
    }

    /** 프로필 사진 넣기·바꾸기·빼기. 바꾸면 옛 사진을 지운다. */
    @Bean
    com.jaeychoi.omnime.domain.user.account.ChangeProfilePhoto changeProfilePhoto(
            UserRepository users, com.jaeychoi.omnime.domain.user.account.ProfilePhotoAssets profilePhotoAssets) {
        return new com.jaeychoi.omnime.domain.user.account.ChangeProfilePhoto(users, profilePhotoAssets);
    }

    @Bean
    com.jaeychoi.omnime.domain.asset.DeleteAsset deleteAsset(AssetRepository assets, AssetStorage storage) {
        return new com.jaeychoi.omnime.domain.asset.DeleteAsset(assets, storage);
    }

    /** {@code domain:user}는 자산을 모르므로 프로필 사진의 자산 확인·지우기를 여기서 엮는다. */
    @Bean
    com.jaeychoi.omnime.domain.user.account.ProfilePhotoAssets profilePhotoAssets(
            AssetRepository assets, com.jaeychoi.omnime.domain.asset.DeleteAsset deleteAsset) {
        return new AssetProfilePhotos(assets, deleteAsset);
    }

    /** 시간대를 바꾸는 유일한 자리. AI가 상대 날짜를 푸는 기준이라 사람이 옮겨 다니면 따라가야 한다. */
    @Bean
    ChangeUserTimezone changeUserTimezone(UserRepository users) {
        return new ChangeUserTimezone(users);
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
            SignupTokenService signupTokens,
            com.jaeychoi.omnime.domain.user.auth.port.RestoreTokenService restoreTokens,
            @Value("${account.withdrawal.grace-period}") Duration withdrawalGracePeriod) {
        return new SignInWithSocialIdToken(
                verifier, users, tokenPairs, signupTokens, restoreTokens, withdrawalGracePeriod, Clock.systemUTC());
    }

    @Bean
    com.jaeychoi.omnime.domain.user.auth.usecase.RestoreWithdrawnUser restoreWithdrawnUser(
            com.jaeychoi.omnime.domain.user.auth.port.RestoreTokenService restoreTokens,
            UserRepository users,
            NotificationSettingsRepository notificationSettings,
            TokenPairIssuer tokenPairs,
            @Value("${account.withdrawal.grace-period}") Duration withdrawalGracePeriod) {
        return new com.jaeychoi.omnime.domain.user.auth.usecase.RestoreWithdrawnUser(
                restoreTokens, users, notificationSettings, tokenPairs, withdrawalGracePeriod, Clock.systemUTC());
    }

    @Bean
    com.jaeychoi.omnime.domain.user.account.AnonymizeWithdrawnUsers anonymizeWithdrawnUsers(
            UserRepository users,
            com.jaeychoi.omnime.domain.user.account.WithdrawnUserAnonymizer anonymizer,
            com.jaeychoi.omnime.domain.user.account.ProfilePhotoAssets profilePhotoAssets,
            @Value("${account.withdrawal.grace-period}") Duration withdrawalGracePeriod) {
        return new com.jaeychoi.omnime.domain.user.account.AnonymizeWithdrawnUsers(
                users, anonymizer, profilePhotoAssets, withdrawalGracePeriod, Clock.systemUTC());
    }

    @Bean
    com.jaeychoi.omnime.domain.asset.DeleteAssetObjectsOfUser deleteAssetObjectsOfUser(
            AssetRepository assets, AssetStorage storage) {
        return new com.jaeychoi.omnime.domain.asset.DeleteAssetObjectsOfUser(assets, storage);
    }

    /** {@code domain:user}는 {@code domain:asset}을 알지 못하므로 탈퇴 계정의 파일을 지우는 일은 여기서 엮는다. */
    @Bean
    com.jaeychoi.omnime.domain.user.account.WithdrawnUserFiles withdrawnUserFiles(
            com.jaeychoi.omnime.domain.asset.DeleteAssetObjectsOfUser deleteAssetObjects) {
        return deleteAssetObjects::deleteAll;
    }

    @Bean
    com.jaeychoi.omnime.domain.user.account.PurgeWithdrawnUsers purgeWithdrawnUsers(
            UserRepository users,
            com.jaeychoi.omnime.domain.user.account.WithdrawnUserFiles files,
            com.jaeychoi.omnime.domain.user.account.WithdrawnUserPurger purger,
            @Value("${account.withdrawal.content-retention}") java.time.Period contentRetention) {
        return new com.jaeychoi.omnime.domain.user.account.PurgeWithdrawnUsers(
                users, files, purger, contentRetention, Clock.systemUTC());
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
    RefreshAccessToken refreshAccessToken(
            RefreshTokenStore refreshTokens, TokenPairIssuer tokenPairs, UserRepository users) {
        return new RefreshAccessToken(refreshTokens, tokenPairs, users);
    }

    /**
     * 정리 구현은 관심사마다 하나씩이고 목록으로 받는다. 탈퇴가 관심사를 하나씩 이름으로 부르면 새
     * 관심사가 생길 때마다 {@code domain:user}가 그것을 알아야 하고, 그 순간 도메인 모듈끼리
     * 의존하지 않는다는 규칙이 깨진다.
     */
    @Bean
    WithdrawUser withdrawUser(
            UserRepository users,
            RefreshTokenStore refreshTokens,
            List<WithdrawalBlocker> withdrawalBlockers,
            List<WithdrawalTeardown> withdrawalTeardowns,
            AfterCommit afterCommit) {
        return new WithdrawUser(
                users, refreshTokens, withdrawalBlockers, withdrawalTeardowns, afterCommit, Clock.systemUTC());
    }

    /** 모임에 남아 있으면 탈퇴를 막는다. {@code domain:user}는 모임을 모르므로 여기서 엮는다. */
    @Bean
    WithdrawalBlocker teamWithdrawalBlocker(ListTeamsBlockingWithdrawal listTeamsBlockingWithdrawal) {
        return new TeamWithdrawalBlocker(listTeamsBlockingWithdrawal);
    }

    @Bean
    WithdrawalTeardown teamWithdrawalTeardown(CancelJoinRequest cancelJoinRequest) {
        return new TeamWithdrawalTeardown(cancelJoinRequest);
    }

    @Bean
    WithdrawalTeardown notificationSettingsWithdrawalTeardown(NotificationSettingsRepository notificationSettings) {
        return new NotificationSettingsWithdrawalTeardown(notificationSettings);
    }

    @Bean
    WithdrawalTeardown automationSettingsWithdrawalTeardown(AutomationSettingsRepository automationSettings) {
        return new AutomationSettingsWithdrawalTeardown(automationSettings);
    }

    @Bean
    WithdrawalTeardown scheduleSharingWithdrawalTeardown(MySharing mySharing) {
        return new ScheduleSharingWithdrawalTeardown(mySharing);
    }

    @Bean
    WithdrawalTeardown deviceTokenWithdrawalTeardown(DeviceTokenRepository deviceTokens) {
        return new DeviceTokenWithdrawalTeardown(deviceTokens);
    }

    @Bean
    WithdrawalTeardown integrationWithdrawalTeardown(
            IntegrationConnectionRepository connections,
            IntegrationRoomRepository rooms,
            MessageSubscriptionRepository subscriptions,
            IntegrationOAuthGateway oauth,
            CalendarSyncIdentityRepository calendarSyncIdentities,
            CalendarSyncLinkRepository calendarSyncLinks,
            CalendarAccountRepository calendarAccounts,
            List<MessageSubscriptionGateway> subscriptionGateways,
            PolledRoomRepository polledRooms) {
        return new IntegrationWithdrawalTeardown(
                connections,
                rooms,
                subscriptions,
                oauth,
                calendarSyncIdentities,
                calendarSyncLinks,
                calendarAccounts,
                subscriptionGateways.stream()
                        .collect(java.util.stream.Collectors.toMap(
                                MessageSubscriptionGateway::providerKey, gateway -> gateway)),
                polledRooms);
    }

    @Bean
    ListColorThemes listColorThemes(ColorThemeRepository themes) {
        return new ListColorThemes(themes);
    }

    @Bean
    ManageColorThemes manageColorThemes(ColorThemeStore themes, RecordAdminAction recordAdminAction) {
        return new ManageColorThemes(themes, new AdminColorThemeChangeLog(recordAdminAction));
    }

    @Bean
    GetAppVersionPolicy getAppVersionPolicy(AppVersionPolicyRepository policies) {
        return new GetAppVersionPolicy(policies);
    }

    @Bean
    ManageAppVersionPolicies manageAppVersionPolicies(
            AppVersionPolicyRepository policies, RecordAdminAction recordAdminAction) {
        return new ManageAppVersionPolicies(policies, new AdminAppVersionPolicyChangeLog(recordAdminAction));
    }

    @Bean
    ListNotices listNotices(NoticeRepository notices) {
        return new ListNotices(notices, Clock.systemUTC());
    }

    @Bean
    GetNotice getNotice(NoticeRepository notices, NoticeImageSizes imageSizes, NoticeBodyReader bodyReader) {
        return new GetNotice(notices, imageSizes, bodyReader, Clock.systemUTC());
    }

    /** 문의·신고 접수에서 운영 건을 연다. 스위치({@code support.enabled})가 꺼져 있으면 아무것도 하지 않는다. */
    @Bean
    OpenSupportCase openSupportCase(
            SupportCases supportCases, SupportProperties support, ReplyTemplates replyTemplates) {
        return new OpenSupportCase(supportCases, support.toSettings(), replyTemplates);
    }

    @Bean
    SupportIntakes supportIntakes(OpenSupportCase openSupportCase) {
        return new SupportIntakes(openSupportCase, Clock.systemUTC());
    }

    @Bean
    ReplyTemplates replyTemplates() {
        return new ReplyTemplates();
    }

    /** 사용자에게 가는 글이 지나는 하나뿐인 문. */
    @Bean
    ReplyGuard replyGuard(SupportProperties support, KnownNames knownNames) {
        return new ReplyGuard(support.toGuardSettings(), knownNames);
    }

    @Bean
    SupportAwareNotices supportAwareNotices(
            SupportCases supportCases, ReporterMessages reporterMessages, ReplyTemplates replyTemplates) {
        return new SupportAwareNotices(supportCases, reporterMessages, replyTemplates, Clock.systemUTC());
    }

    @Bean
    SupportCaseExecutor supportCaseExecutor(
            AnswerInquiry answerInquiry,
            ResolveReport resolveReport,
            CaseRecipients caseRecipients,
            SendPushNotification sendPushNotification) {
        return new SupportCaseExecutor(
                answerInquiry, resolveReport, caseRecipients, sendPushNotification, Clock.systemUTC());
    }

    /**
     * 문의·신고 분류 에이전트. 앱의 Omni와 <b>다른 관문</b>을 따로 세운다 — 이 관문에는 분류 도구만 있어, 모델이 Omni의 도구 이름을
     * 대도 없는 도구다. 분류 도구는 참조를 만들지 않으므로 보이는 것 검사는 모두 거절한다. 관문과 실행기는 빈으로 내놓지 않는다(앱의 것과
     * 섞이지 않게).
     */
    @Bean
    SupportTriageAgents.Runtime supportAgents(
            AgentModel agentModel,
            AiUsageLedger aiUsageLedger,
            ConversationRefs conversationRefs,
            ObjectMapper objectMapper,
            InterpretationQuota interpretationQuota,
            UserTimezoneResolver interpretationTimezones,
            SupportCases supportCases,
            CaseRecipients caseRecipients,
            AdminReportRepository adminReportRepository,
            UserModerationCounts userModerationCounts,
            LogArchive logArchive,
            InterpretationJobRepository interpretationJobRepository,
            IntegrationConnectionRepository integrationConnectionRepository,
            CaseDetails caseDetails,
            SupportDecisions supportDecisions,
            PromptRegistry promptRegistry,
            SupportProperties support) {
        return SupportTriageAgents.runtime(
                agentModel,
                aiUsageLedger,
                conversationRefs,
                objectMapper,
                interpretationQuota,
                interpretationTimezones,
                supportCases,
                caseRecipients,
                adminReportRepository,
                userModerationCounts,
                logArchive,
                interpretationJobRepository,
                integrationConnectionRepository,
                caseDetails,
                supportDecisions,
                promptRegistry,
                support.guard().promptCanary());
    }

    @Bean
    CaseTriager caseTriager(
            SupportTriageAgents.Runtime supportAgents,
            SupportDecisions supportDecisions,
            CaseDetails caseDetails,
            CaseRecipients caseRecipients,
            AdminReportRepository adminReportRepository,
            UserModerationCounts userModerationCounts) {
        return new RoutedCaseTriager(
                supportDecisions,
                supportAgents.writer(),
                caseDetails,
                caseRecipients,
                adminReportRepository,
                userModerationCounts);
    }

    /** 문의·신고에서 고르기만 하는 자리 — 판단 모델. 사용량은 건 주인 몫으로 남는다. */
    @Bean
    SupportDecisions supportDecisions(DecisionGateway decisionGateway, AiUsageLedger aiUsageLedger) {
        return new SupportDecisions(new RecordingDecisionGateway(decisionGateway, aiUsageLedger, Clock.systemUTC()));
    }

    @Bean
    TriageSupportCase triageSupportCase(
            SupportCases supportCases,
            CaseTriager caseTriager,
            SupportCaseExecutor supportCaseExecutor,
            ReplyGuard replyGuard,
            ReplyTemplates replyTemplates,
            SupportProperties support) {
        TriageSettings settings = support.toTriageSettings();
        return new TriageSupportCase(
                supportCases,
                caseTriager,
                new AutoReplyPolicy(settings),
                supportCaseExecutor,
                replyGuard,
                replyTemplates,
                settings,
                Clock.systemUTC());
    }

    @Bean
    CaseInvestigator caseInvestigator(SupportTriageAgents.Runtime supportAgents) {
        return supportAgents.investigator();
    }

    @Bean
    InvestigateSupportCase investigateSupportCase(
            SupportCases supportCases,
            CaseInvestigator caseInvestigator,
            ReplyTemplates replyTemplates,
            ReplyGuard replyGuard,
            CaseViews caseViews,
            OpsChannel opsChannel,
            PostSupportCase postSupportCase) {
        return new InvestigateSupportCase(
                supportCases,
                caseInvestigator,
                new EvidenceCheck(),
                replyTemplates,
                replyGuard,
                caseViews,
                opsChannel,
                postSupportCase,
                Clock.systemUTC());
    }

    @Bean
    CaseViews caseViews(SupportProperties support) {
        return new CaseViews(support.toSettings());
    }

    /** 사람을 기다리는 건을 운영 채널에 올리고, 버튼 뒤에 메시지를 고친다. */
    @Bean
    PostSupportCase postSupportCase(
            SupportCases supportCases, CaseDetails caseDetails, CaseViews caseViews, OpsChannel opsChannel) {
        return new PostSupportCase(supportCases, caseDetails, caseViews, opsChannel, Clock.systemUTC());
    }

    @Bean
    HandleOpsInteraction handleOpsInteraction(
            OpsInteractionGateway opsInteractionGateway,
            SupportCases supportCases,
            DecideSupportCase decideSupportCase,
            PostSupportCase postSupportCase,
            ReplyTemplates replyTemplates,
            InvestigateAlert investigateAlert) {
        return new HandleOpsInteraction(
                opsInteractionGateway,
                supportCases,
                decideSupportCase,
                postSupportCase,
                replyTemplates,
                investigateAlert);
    }

    /** 서버 에러 알림의 [조사]. 운영자만, 같은 에러는 한 시간에 한 번, 결과는 그 알림 아래 스레드에. */
    @Bean
    InvestigateAlert investigateAlert(
            Operators operators,
            SupportTriageAgents.Runtime supportAgents,
            CaseViews caseViews,
            OpsChannel opsChannel) {
        return new InvestigateAlert(
                operators,
                supportAgents.alertInvestigator(),
                new EvidenceCheck(),
                caseViews,
                opsChannel,
                Clock.systemUTC());
    }

    /** 운영 채널의 버튼을 응답 뒤에 실행한다. 사람이 누르는 일이라 드물고, 하나하나 가벼운 스레드에서 돈다. */
    @Bean
    java.util.concurrent.Executor opsExecutor() {
        return java.util.concurrent.Executors.newThreadPerTaskExecutor(
                Thread.ofVirtual().name("ops-interaction-", 0).factory());
    }

    /** 운영 채널의 버튼 하나. */
    @Bean
    DecideSupportCase decideSupportCase(
            SupportCases supportCases,
            Operators operators,
            SupportCaseExecutor supportCaseExecutor,
            ReplyGuard replyGuard,
            ReplyTemplates replyTemplates) {
        return new DecideSupportCase(
                supportCases, operators, supportCaseExecutor, replyGuard, replyTemplates, Clock.systemUTC());
    }

    @Bean
    SubmitInquiry submitInquiry(InquiryRepository inquiries, SupportIntakes supportIntakes) {
        return new SubmitInquiry(inquiries, supportIntakes.inquiries());
    }

    @Bean
    ListMyInquiries listMyInquiries(InquiryInbox inquiryInbox) {
        return new ListMyInquiries(inquiryInbox);
    }

    /** 답이 온 문의를 열면 읽은 것으로 적는다. 그 시각의 출처가 여기다. */
    @Bean
    GetMyInquiry getMyInquiry(InquiryInbox inquiryInbox) {
        return new GetMyInquiry(inquiryInbox, Clock.systemUTC());
    }

    @Bean
    CountUnreadInquiryAnswers countUnreadInquiryAnswers(InquiryInbox inquiryInbox) {
        return new CountUnreadInquiryAnswers(inquiryInbox);
    }

    /** 메모 한 장의 글자 수는 쓴 사람의 요금제로 잰다. 쓰기와 고치기가 같은 값을 본다. */
    @Bean
    MemoText memoText(ResolveUserPlan plans) {
        return new MemoText((UserLimit) userId -> plans.of(userId).limits().maxMemoLength());
    }

    /** 메모 수도 요금제가 정한다. 새로 쓸 때만 본다 — 이미 한도보다 많이 가진 사람의 메모는 그대로 둔다. */
    @Bean
    WriteMemo writeMemo(MemoRepository memos, MemoText memoText, ResolveUserPlan plans) {
        return new WriteMemo(
                memos, memoText, (UserLimit) userId -> plans.of(userId).limits().maxMemos(), Clock.systemUTC());
    }

    @Bean
    EditMemo editMemo(MemoRepository memos, MemoText memoText) {
        return new EditMemo(memos, memoText, Clock.systemUTC());
    }

    @Bean
    GetMemo getMemo(MemoRepository memos) {
        return new GetMemo(memos);
    }

    @Bean
    ListMemos listMemos(MemoRepository memos) {
        return new ListMemos(memos);
    }

    @Bean
    DeleteMemo deleteMemo(MemoRepository memos) {
        return new DeleteMemo(memos);
    }

    /** AI에 보내며 메모장에서 빼는 메모. 한 번에 고를 수 있는 수는 가질 수 있는 메모 수와 같다. */
    @Bean
    TakeMemos takeMemos(MemoRepository memos, ResolveUserPlan plans) {
        return new TakeMemos(
                memos, (UserLimit) userId -> plans.of(userId).limits().maxMemos());
    }

    @Bean
    GetNotificationSettings getNotificationSettings(
            UserRepository users, NotificationSettingsRepository notificationSettings) {
        return new GetNotificationSettings(users, notificationSettings);
    }

    @Bean
    UpdateNotificationSettings updateNotificationSettings(
            UserRepository users,
            NotificationSettingsRepository notificationSettings,
            UserConsentRepository userConsents) {
        return new UpdateNotificationSettings(users, notificationSettings, userConsents, Clock.systemUTC());
    }

    /**
     * 등록 요청이 환경을 말하지 않았을 때 쓸 기본값은 설정에서 온다. {@code @Value}로 읽지 않는 이유는
     * 빈 문자열 때문이다 — {@code APNS_ENVIRONMENT=}처럼 값 없이 적으면 {@code ${...:SANDBOX}}의 기본값이
     * 무시되고 빈 문자열이 그대로 들어와 enum 변환에서 기동이 죽는다. 정규화를 끝낸 record를 받는다.
     */
    @Bean
    RegisterDeviceToken registerDeviceToken(
            ActiveUserChecker activeUsers, DeviceTokenRepository deviceTokens, PushProperties pushProperties) {
        return new RegisterDeviceToken(
                activeUsers, deviceTokens, pushProperties.apns().environment(), Clock.systemUTC());
    }

    @Bean
    UnregisterDeviceToken unregisterDeviceToken(DeviceTokenRepository deviceTokens) {
        return new UnregisterDeviceToken(deviceTokens);
    }

    @Bean
    PushRecipientPolicy pushRecipientPolicy(NotificationSettingsRepository notificationSettings) {
        return new SettingsPushRecipientPolicy(notificationSettings);
    }

    /** 수신 설정과 다른 물음이라 판정도 따로다. 자세한 이유는 {@link ActiveUserChecker}에 있다. */
    @Bean
    ActiveUserChecker activeUserChecker(AccountStanding accountStanding) {
        return new AccountActiveUserChecker(accountStanding);
    }

    /** 계정이 지금 요청을 받을 수 있는가(탈퇴·정지). 요청 필터와 푸시 발송이 같은 판정을 쓴다. */
    @Bean
    AccountStanding accountStanding(UserRepository users, UserSuspensions userSuspensions) {
        return new AccountStanding(users, userSuspensions, Clock.systemUTC());
    }

    /** 푸시를 보내는 유일한 입구. 트리거는 {@code PushGateway}가 아니라 이 유스케이스를 주입받는다. */
    @Bean
    SendPushNotification sendPushNotification(
            ActiveUserChecker activeUsers,
            PushRecipientPolicy pushRecipients,
            PushDeliveryLedger pushDeliveries,
            PushGateway pushGateway,
            PushSenderBlocks pushSenderBlocks) {
        return new SendPushNotification(
                activeUsers, pushRecipients, pushDeliveries, pushGateway, pushSenderBlocks, Clock.systemUTC());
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
    CreateSchedule createSchedule(
            ScheduleRepository schedules,
            ScheduleCategoryOwnership categories,
            ItineraryCategories itineraries,
            RecordScheduleEdit recordScheduleEdit,
            ShiftTypes shiftTypes) {
        return new CreateSchedule(schedules, categories, itineraries, recordScheduleEdit, shiftTypes);
    }

    /** 캘린더 동기화의 묶음 만들기. 확인은 트랜잭션 밖, 쓰기는 {@link SaveNewSchedules}의 트랜잭션 하나. */
    @Bean
    CreateSchedules createSchedules(
            ScheduleRepository schedules,
            ScheduleCategoryOwnership categories,
            ItineraryCategories itineraries,
            SaveNewSchedules saveNewSchedules,
            ShiftTypes shiftTypes) {
        return new CreateSchedules(schedules, categories, itineraries, saveNewSchedules, shiftTypes);
    }

    /** 근무 종류와 그 시간대 — 일정 쪽이 묻는다(반복 막기·근무 만들기·시간대 바꾸기). */
    @Bean
    ShiftTypes shiftTypes(ScheduleCategoryRepository categories, CategoryShiftTypes categoryShiftTypes) {
        return new ShiftCategoryLookup(categories, categoryShiftTypes);
    }

    /**
     * 근무의 연장 남기기·고치기·지우기와 근무 종료 알림의 답 — 개인 근무는 주인만, 모임 근무는 배정된 멤버 본인만(연장 기획 2026-10-31).
     */
    @Bean
    RecordShiftOvertime recordShiftOvertime(
            ScheduleRepository scheduleRepository,
            ShiftOvertimes shiftOvertimes,
            ShiftOvertimeAsks shiftOvertimeAsks,
            Clock clock) {
        return new RecordShiftOvertime(scheduleRepository, shiftOvertimes, shiftOvertimeAsks, clock);
    }

    /** 근무 연장 알림 — 근무 종료 알림(근무마다 한 번)과 근무표가 근무를 바꿔 연장을 지운 소식(커밋 뒤). */
    @Bean
    ShiftOvertimeEvents shiftOvertimeEvents(
            SendPushNotification sendPushNotification, TeamDirectory teamDirectory, AfterCommit afterCommit) {
        return new ShiftOvertimePushes(sendPushNotification, teamDirectory, afterCommit);
    }

    /** 근무 종료 알림 정기 작업의 본체 — 실제 끝이 지난 근무에 한 번 묻는다. 같은 알림은 상태 줄과 발송 원장이 막는다. */
    @Bean
    AskShiftOvertimes askShiftOvertimes(
            ShiftOvertimeAsks shiftOvertimeAsks,
            ScheduleShifts scheduleShifts,
            ShiftOvertimeEvents shiftOvertimeEvents,
            Clock clock,
            ShiftOvertimeProperties properties) {
        return new AskShiftOvertimes(
                shiftOvertimeAsks, scheduleShifts, shiftOvertimeEvents, clock, properties.lookback());
    }

    /** 근무표가 근무를 지울 때 그 연장도 지우고 알린다. 지난날 근무의 연장은 남는다. */
    @Bean
    DropShiftOvertimes dropShiftOvertimes(
            ShiftOvertimes shiftOvertimes, ShiftOvertimeEvents shiftOvertimeEvents, Clock clock) {
        return new DropShiftOvertimes(shiftOvertimes, shiftOvertimeEvents, clock);
    }

    @Bean
    ShiftBatchLimit shiftBatchLimit(PlanProperties plans) {
        return plans.shift().toDomain();
    }

    /** 근무 여러 날 만들기. 확인은 트랜잭션 밖, 쓰기는 {@link SaveNewSchedules}의 트랜잭션 하나. */
    @Bean
    CreateShiftSchedules createShiftSchedules(
            ScheduleCategoryOwnership categories,
            ShiftTypes shiftTypes,
            ShiftDays shiftDays,
            SaveNewSchedules saveNewSchedules,
            ShiftBatchLimit shiftBatchLimit) {
        return new CreateShiftSchedules(categories, shiftTypes, shiftDays, saveNewSchedules, shiftBatchLimit);
    }

    @Bean
    ListCategoryShiftTypes listCategoryShiftTypes(
            ScheduleCategoryRepository categories, CategoryShiftTypes categoryShiftTypes) {
        return new ListCategoryShiftTypes(categories, categoryShiftTypes);
    }

    @Bean
    ReplaceCategoryShiftTypes replaceCategoryShiftTypes(
            ScheduleCategoryRepository categories, CategoryShiftTypes categoryShiftTypes) {
        return new ReplaceCategoryShiftTypes(categories, categoryShiftTypes);
    }

    @Bean
    SaveNewSchedules saveNewSchedules(ScheduleRepository schedules, RecordScheduleEdit recordScheduleEdit) {
        return new SaveNewSchedules(schedules, recordScheduleEdit);
    }

    @Bean
    PairExternalCalendars pairExternalCalendars(
            ExternalCalendarPairs pairs, UpdateSharedSchedule updateSharedSchedule) {
        return new PairExternalCalendars(pairs, updateSharedSchedule);
    }

    /**
     * 공유 일정·모임 일정의 수정 기록을 남긴다. 고치는 길(앱의 수정·회차·하위 작업·코스, AI 제안 반영, 모임 일정 성격 바꾸기)이 고치는 일을 이것으로
     * 감싼다.
     */
    @Bean
    RecordScheduleEdit recordScheduleEdit(
            ScheduleEditHistory scheduleEditHistory,
            ScheduleRepository schedules,
            ScheduleSteps steps,
            CourseStops courseStops,
            ScheduleMembers members,
            TeamScheduleRecords teamScheduleRecords) {
        return new RecordScheduleEdit(
                scheduleEditHistory, schedules, steps, courseStops, members, teamScheduleRecords, Clock.systemUTC());
    }

    /** 수정 기록 읽기 — 일정에 함께하는 사람만. */
    @Bean
    ListScheduleEditHistory listScheduleEditHistory(
            ResolveScheduleAccess resolveScheduleAccess,
            ScheduleMembers members,
            ScheduleEditHistory scheduleEditHistory) {
        return new ListScheduleEditHistory(resolveScheduleAccess, members, scheduleEditHistory);
    }

    @Bean
    GetSchedule getSchedule(ScheduleRepository schedules) {
        return new GetSchedule(schedules);
    }

    @Bean
    ListSchedules listSchedules(
            ScheduleRepository schedules, JoinedScheduleQueries joined, ScheduleMembers scheduleMembers) {
        return new ListSchedules(withJoined(schedules, joined, scheduleMembers), Clock.systemUTC());
    }

    @Bean
    ListSchedulesInRange listSchedulesInRange(
            ScheduleRepository schedules, JoinedScheduleQueries joined, ScheduleMembers scheduleMembers) {
        return new ListSchedulesInRange(withJoined(schedules, joined, scheduleMembers));
    }

    @Bean
    ListScheduleOccurrences listScheduleOccurrences(
            ScheduleRepository schedules,
            JoinedScheduleQueries joined,
            ScheduleMembers scheduleMembers,
            ScheduleOccurrenceOverrides occurrenceOverrides,
            TeamScheduleRecords teamScheduleRecords,
            @Value("${schedule.occurrences.max-range-days}") int maxRangeDays) {
        return new ListScheduleOccurrences(
                withJoined(schedules, joined, scheduleMembers), occurrenceOverrides, maxRangeDays, teamScheduleRecords);
    }

    /** 겹치는 내 일정. 반복을 볼 날 수는 회차 조회의 상한 설정 그대로다 — 새 숫자를 두지 않는다. */
    @Bean
    FindScheduleConflicts findScheduleConflicts(
            ScheduleRepository schedules,
            JoinedScheduleQueries joined,
            ScheduleMembers scheduleMembers,
            ListScheduleOccurrences listScheduleOccurrences,
            @Value("${schedule.occurrences.max-range-days}") int maxRangeDays) {
        return new FindScheduleConflicts(
                withJoined(schedules, joined, scheduleMembers),
                listScheduleOccurrences,
                scheduleMembers,
                maxRangeDays,
                Clock.systemUTC());
    }

    @Bean
    ReviseOccurrence reviseOccurrence(ScheduleOccurrenceOverrides occurrenceOverrides) {
        return new ReviseOccurrence(occurrenceOverrides);
    }

    @Bean
    CancelOccurrence cancelOccurrence(ScheduleOccurrenceOverrides occurrenceOverrides) {
        return new CancelOccurrence(occurrenceOverrides);
    }

    @Bean
    RestoreOccurrence restoreOccurrence(ScheduleOccurrenceOverrides occurrenceOverrides) {
        return new RestoreOccurrence(occurrenceOverrides);
    }

    @Bean
    PreviewSeriesEdit previewSeriesEdit(ScheduleRepository schedules, ScheduleOccurrenceOverrides occurrenceOverrides) {
        return new PreviewSeriesEdit(schedules, occurrenceOverrides);
    }

    /**
     * 챌린지·기념일 종류는 "이 일정부터 앞으로 전부"로 쪼개지 않는다(2026-09-25 결정 Q-B). 종류의 성격은 카테고리 도메인이
     * 들고 있어 여기서 엮는다.
     */
    @Bean
    SplitScheduleSeries splitScheduleSeries(
            ScheduleRepository schedules,
            ScheduleOccurrenceOverrides occurrenceOverrides,
            ScheduleSeriesSplits seriesSplits,
            ScheduleCategoryOwnership scheduleCategoryOwnership,
            ScheduleCategoryRepository categories,
            TeamScheduleRecords teamScheduleRecords) {
        return new SplitScheduleSeries(
                schedules, occurrenceOverrides, seriesSplits, scheduleCategoryOwnership, new UnsplittableCategories() {
                    @Override
                    public boolean contains(UUID userId, UUID categoryId) {
                        return categories.findAllByUserId(userId).stream()
                                .anyMatch(category -> category.id().equals(categoryId)
                                        && (category.type() == CategoryType.CHALLENGE
                                                || category.type() == CategoryType.ANNIVERSARY));
                    }

                    /** 모임 일정은 성격이 일정에 적혀 있다. */
                    @Override
                    public boolean containsTeamSchedule(UUID scheduleId) {
                        return teamScheduleRecords
                                .teamOf(scheduleId)
                                .map(team -> team.categoryType() == TeamCategoryType.CHALLENGE
                                        || team.categoryType() == TeamCategoryType.ANNIVERSARY)
                                .orElse(false);
                    }
                });
    }

    @Bean
    SearchSchedules searchSchedules(
            ScheduleRepository schedules, JoinedScheduleQueries joined, ScheduleMembers scheduleMembers) {
        return new SearchSchedules(withJoined(schedules, joined, scheduleMembers), Clock.systemUTC());
    }

    @Bean
    UpdateSchedule updateSchedule(
            ScheduleRepository schedules,
            ScheduleCategoryOwnership categories,
            ItineraryCategories itineraries,
            ShiftTypes shiftTypes) {
        return new UpdateSchedule(schedules, categories, itineraries, shiftTypes);
    }

    @Bean
    DeleteSchedule deleteSchedule(ScheduleRepository schedules) {
        return new DeleteSchedule(schedules);
    }

    /**
     * 일정 공유의 앞문들. 앱의 상세·수정·삭제·체크·회차 편집이 이것을 지나 "누가 어떤 자리로 닿는가"를 본다. AI가 일정을
     * 고치는 길은 여기를 지나지 않는다 — 소유자의 일정만 고친다(결정 2026-09-25).
     */
    @Bean
    ResolveScheduleAccess resolveScheduleAccess(
            ScheduleMembers members,
            TeamScheduleRecords teamScheduleRecords,
            TeamDirectory teamDirectory,
            BlockedPeople blockedPeople) {
        return new ResolveScheduleAccess(members, teamScheduleRecords, teamDirectory, blockedPeople);
    }

    @Bean
    ViewSchedule viewSchedule(
            ResolveScheduleAccess resolveScheduleAccess,
            ScheduleRepository schedules,
            ScheduleMembers members,
            ShareLinks shareLinks) {
        return new ViewSchedule(resolveScheduleAccess, schedules, members, shareLinks, Clock.systemUTC());
    }

    @Bean
    EditSharedSchedule editSharedSchedule(
            ResolveScheduleAccess resolveScheduleAccess,
            ScheduleMembers members,
            TeamScheduleRecords teamScheduleRecords,
            TeamScheduleChanges teamScheduleChanges,
            RecordScheduleEdit recordScheduleEdit) {
        return new EditSharedSchedule(
                resolveScheduleAccess,
                members,
                Clock.systemUTC(),
                teamScheduleRecords,
                teamScheduleChanges,
                recordScheduleEdit);
    }

    @Bean
    UpdateSharedSchedule updateSharedSchedule(
            ResolveScheduleAccess resolveScheduleAccess,
            ScheduleRepository schedules,
            UpdateSchedule updateSchedule,
            ScheduleMembers members,
            TeamScheduleChanges teamScheduleChanges,
            RecordScheduleEdit recordScheduleEdit) {
        return new UpdateSharedSchedule(
                resolveScheduleAccess,
                schedules,
                updateSchedule,
                members,
                Clock.systemUTC(),
                teamScheduleChanges,
                recordScheduleEdit);
    }

    /**
     * "모임 일정이 바뀌었다" 창구 — 날짜·시간을 바꿀 수 있는 고치기 길이 전부 부른다(다시 묻기). 시간·장소 변경 알림은 모임 일정 알림이
     * 받는다. 다시 묻기 줄은 한 트랜잭션이다 — 유스케이스의 {@code @Transactional}.
     */
    @Bean
    TeamScheduleChanges teamScheduleChanges(
            TeamScheduleRecords teamScheduleRecords, ScheduleMembers members, TeamSchedulePushes teamSchedulePushes) {
        return new TeamScheduleChanges(teamScheduleRecords, members, teamSchedulePushes, Clock.systemUTC());
    }

    /**
     * 모임 일정 알림 — 일정 쪽 소식({@link TeamScheduleEvents})과 날짜·시간·장소 변경({@code TeamScheduleChangeNotices})을 함께
     * 받는다. 문구는 이 모듈에 있고 커밋된 뒤에 보낸다 — 일정 도메인은 알림 도메인을 모른다.
     */
    @Bean
    TeamSchedulePushes teamSchedulePushes(
            SendPushNotification sendPushNotification,
            ScheduleMembers scheduleMembers,
            ScheduleRepository schedules,
            ScheduleOccurrenceOverrides occurrenceOverrides,
            TeamScheduleRecords teamScheduleRecords,
            TeamDirectory teamDirectory,
            UserRepository users,
            AfterCommit afterCommit) {
        return new TeamSchedulePushes(
                sendPushNotification,
                scheduleMembers,
                schedules,
                occurrenceOverrides,
                teamScheduleRecords,
                teamDirectory,
                users,
                afterCommit);
    }

    @Bean
    DeleteOrLeaveSchedule deleteOrLeaveSchedule(
            ResolveScheduleAccess resolveScheduleAccess,
            DeleteSchedule deleteSchedule,
            ScheduleMembers members,
            TogetherChallenges together,
            TeamScheduleRecords teamScheduleRecords,
            TeamSchedulePushes teamSchedulePushes) {
        return new DeleteOrLeaveSchedule(
                resolveScheduleAccess,
                deleteSchedule,
                members,
                together::settleOpen,
                teamScheduleRecords,
                teamSchedulePushes,
                Clock.systemUTC());
    }

    /**
     * 함께하는 챌린지. 알림은 이 모듈에서 보낸다 — 일정 도메인은 알림 도메인을 모른다.
     */
    @Bean
    TogetherChallenges togetherChallenges(
            TogetherLedger ledger,
            ScheduleMembers members,
            ScheduleRepository schedules,
            SendPushNotification sendPushNotification,
            TeamScheduleRecords teamScheduleRecords,
            Clock clock) {
        return new TogetherChallenges(
                ledger,
                members,
                schedules,
                new TogetherChallengePushes(sendPushNotification, members),
                clock,
                teamScheduleRecords);
    }

    /**
     * 완료 — 체크 장부에서 읽는다(재설계 PR-E). 혼자 하는 일정은 체크가 곧 완료이고, 함께하는 챌린지는 모두 해냈는지를 센다. 연속·완료 수·달력·밀린
     * 일 판정이 모두 이것을 읽는다.
     */
    @Bean
    ScheduleCompletions scheduleCompletions(
            TogetherLedger ledger,
            ScheduleMembers members,
            JoinedScheduleQueries joined,
            TeamScheduleRecords teamScheduleRecords) {
        return new CheckedCompletions(ledger, members, joined::findAllByIdIn, teamScheduleRecords);
    }

    @Bean
    CheckOccurrence checkOccurrence(
            ScheduleRepository schedules,
            ScheduleOccurrenceOverrides occurrenceOverrides,
            CompleteScheduleOccurrence completeScheduleOccurrence,
            UncompleteScheduleOccurrence uncompleteScheduleOccurrence,
            TogetherChallenges together,
            ScheduleCompletions completions) {
        return new CheckOccurrence(
                schedules,
                occurrenceOverrides,
                completeScheduleOccurrence,
                uncompleteScheduleOccurrence,
                together,
                completions);
    }

    @Bean
    CompleteScheduleOccurrence completeScheduleOccurrence(
            ScheduleRepository schedules,
            ScheduleCompletions completions,
            ScheduleSteps steps,
            ScheduleStepChecks stepChecks,
            ScheduleOccurrenceOverrides occurrenceOverrides,
            Clock clock) {
        return new CompleteScheduleOccurrence(schedules, completions, steps, stepChecks, occurrenceOverrides, clock);
    }

    @Bean
    UncompleteScheduleOccurrence uncompleteScheduleOccurrence(
            ScheduleRepository schedules,
            ScheduleCompletions completions,
            ScheduleOccurrenceOverrides occurrenceOverrides) {
        return new UncompleteScheduleOccurrence(schedules, completions, occurrenceOverrides);
    }

    @Bean
    ReplaceScheduleSteps replaceScheduleSteps(
            ScheduleRepository schedules,
            ScheduleSteps steps,
            ScheduleStepChecks stepChecks,
            ResolveUserPlan plans,
            @Value("${schedule.steps.max-title-length}") int maxTitleLength,
            Clock clock) {
        return new ReplaceScheduleSteps(
                schedules, steps, stepChecks, new PlanScheduleStepLimit(plans), maxTitleLength, clock);
    }

    /** 메모 한도는 늘 소유자의 요금제로 잰다. 동기화로 들어온 메모는 한도와 상관없이 받는다. */
    @Bean
    ScheduleNotes scheduleNotes(ResolveUserPlan plans) {
        return new ScheduleNotes(new PlanScheduleNotesLimit(plans));
    }

    @Bean
    SetScheduleStepDone setScheduleStepDone(
            ScheduleRepository schedules,
            ScheduleSteps steps,
            ScheduleStepChecks stepChecks,
            ScheduleOccurrenceOverrides occurrenceOverrides,
            Clock clock) {
        return new SetScheduleStepDone(schedules, steps, stepChecks, occurrenceOverrides, clock);
    }

    @Bean
    DeadlineCategories deadlineCategories(ScheduleCategoryRepository categories) {
        return new TodoCategoryIds(categories);
    }

    @Bean
    ItineraryCategories itineraryCategories(
            ScheduleCategoryRepository categories, TeamScheduleRecords teamScheduleRecords) {
        return new ItineraryCategoryIds(categories, teamScheduleRecords);
    }

    @Bean
    CourseStopLimits courseStopLimits(
            @Value("${schedule.course.max-stops}") int maxStops,
            @Value("${schedule.course.max-title-length}") int maxTitleLength,
            @Value("${schedule.course.max-location-length}") int maxLocationLength,
            @Value("${schedule.course.max-memo-length}") int maxMemoLength) {
        return new CourseStopLimits(maxStops, maxTitleLength, maxLocationLength, maxMemoLength);
    }

    @Bean
    ListCourseStops listCourseStops(CourseStops courseStops) {
        return new ListCourseStops(courseStops);
    }

    @Bean
    AddCourseStops addCourseStops(
            ScheduleRepository schedules,
            ItineraryCategories itineraries,
            CourseStops courseStops,
            CourseStopLimits limits,
            Clock clock) {
        return new AddCourseStops(schedules, itineraries, courseStops, limits, clock);
    }

    @Bean
    ChangeCourseStop changeCourseStop(
            ScheduleRepository schedules,
            ItineraryCategories itineraries,
            CourseStops courseStops,
            CourseStopLimits limits) {
        return new ChangeCourseStop(schedules, itineraries, courseStops, limits);
    }

    /** AI 제안 "코스 고치기"의 반영. 더하기·바꾸기·빼기를 한 번에, 기간 밖의 날도 받는다. */
    @Bean
    ReviseCourse reviseCourse(
            ScheduleRepository schedules,
            ItineraryCategories itineraries,
            CourseStops courseStops,
            CourseStopLimits limits,
            Clock clock) {
        return new ReviseCourse(schedules, itineraries, courseStops, limits, clock);
    }

    @Bean
    DeleteCourseStop deleteCourseStop(
            ScheduleRepository schedules, ItineraryCategories itineraries, CourseStops courseStops) {
        return new DeleteCourseStop(schedules, itineraries, courseStops);
    }

    @Bean
    AcceptEditedProposal acceptEditedProposal(
            AcceptScheduleProposal acceptScheduleProposal,
            CreateSchedule createSchedule,
            CreateItinerary createItinerary,
            ProposalOriginLookup proposalOriginLookup,
            EditSharedSchedule editSharedSchedule,
            ReplaceScheduleSteps replaceScheduleSteps,
            ReviseCourse reviseCourse,
            PlatformTransactionManager transactionManager) {
        return new AcceptEditedProposal(
                acceptScheduleProposal,
                createSchedule,
                createItinerary,
                proposalOriginLookup::of,
                editSharedSchedule,
                replaceScheduleSteps,
                reviseCourse,
                new TransactionTemplate(transactionManager));
    }

    @Bean
    CreateItinerary createItinerary(
            CreateSchedule createSchedule,
            AddCourseStops addCourseStops,
            PlatformTransactionManager transactionManager) {
        return new CreateItinerary(createSchedule, addCourseStops, new TransactionTemplate(transactionManager));
    }

    @Bean
    ListOverdueSchedules listOverdueSchedules(
            ScheduleRepository schedules,
            JoinedScheduleQueries joined,
            ScheduleMembers scheduleMembers,
            DeadlineCategories deadlineCategories,
            TeamScheduleRecords teamScheduleRecords,
            @Value("${schedule.overdue.window-days}") int windowDays,
            @Value("${schedule.overdue.max-items}") int maxItems) {
        // 모임 할 일은 종류가 없어 성격으로 고른다 — 만든 사람에게도 밀린 일에 든다.
        return new ListOverdueSchedules(
                new SchedulesWithJoined(
                        schedules, joined, scheduleMembers, TodoCategoryIds.typeNames(), teamScheduleRecords),
                deadlineCategories,
                windowDays,
                maxItems);
    }

    /** 공유 한도는 늘 소유자의 요금제로 잰다. 이 도메인은 요금제를 모르고 숫자만 받는다. */
    @Bean
    SharingAllowances sharingAllowances(ResolveUserPlan plans) {
        return ownerId -> {
            PlanLimits.Sharing sharing = plans.of(ownerId).limits().sharing();
            return new SharingAllowance(
                    sharing.maxSharedSchedules(),
                    sharing.maxMembersPerSchedule(),
                    sharing.shareDurations(),
                    sharing.maxActiveSharePerSchedule(),
                    sharing.shareRoles().stream().map(ScheduleRole::valueOf).toList(),
                    sharing.shareHideFields(),
                    sharing.shareUntilRevoked());
        };
    }

    // ---- 모임 ----

    /**
     * 모임 한도. 이 도메인은 요금제를 모르고 숫자만 받는다 — 모임 수는 그 사람의 요금제로, 멤버 수는 모임장의 요금제로 잰다(유스케이스가
     * 모임장 id로 묻는다).
     */
    @Bean
    TeamAllowances teamAllowances(ResolveUserPlan plans) {
        return userId -> {
            PlanLimits limits = plans.of(userId).limits();
            return new TeamAllowance(limits.maxTeams(), limits.maxMembersPerTeam());
        };
    }

    /**
     * 모임 쪽이 모임 일정에 묻고 시키는 창구 — 앞으로 일정(삭제·끝나는 날 막기), 나가기 전 관리자 후보, 떠나는 사람의 일정 정리, 숨김·
     * 완전 삭제, 들어온 사람을 기념일에 넣기, 사람·수명이 바뀔 때 일정 조율 맞추기. 규칙은 일정 쪽 유스케이스에 있고 이것은 값만 옮긴다.
     */
    @Bean
    TeamSchedules teamSchedules(
            FindUpcomingTeamSchedules findUpcomingTeamSchedules,
            DetachFromTeamSchedules detachFromTeamSchedules,
            HideTeamSchedules hideTeamSchedules,
            IncludeInTeamAnniversaries includeInTeamAnniversaries,
            GlanceMyTeamSchedules glanceMyTeamSchedules,
            CountOpenUpcomingTeamSchedules countOpenUpcomingTeamSchedules,
            AdjustTimePollsToTeam adjustTimePollsToTeam,
            EditRosterMembers editRosterMembers) {
        return new ScheduleSideTeamSchedules(
                findUpcomingTeamSchedules,
                detachFromTeamSchedules,
                hideTeamSchedules,
                includeInTeamAnniversaries,
                glanceMyTeamSchedules,
                countOpenUpcomingTeamSchedules,
                adjustTimePollsToTeam,
                editRosterMembers);
    }

    /** 가입 신청 중·초대 미리보기에 싣는 모임의 앞으로 일정 수(멤버 모두에게 보낸 것만). 수만 준다. */
    @Bean
    CountOpenUpcomingTeamSchedules countOpenUpcomingTeamSchedules(TeamScheduleQueries teamScheduleQueries) {
        return new CountOpenUpcomingTeamSchedules(teamScheduleQueries, Clock.systemUTC());
    }

    /** 내 모임 목록의 다음 일정·기다리는 신청. 내다보는 날 수는 회차 조회의 상한 설정 그대로다 — 새 숫자를 두지 않는다. */
    @Bean
    GlanceMyTeamSchedules glanceMyTeamSchedules(
            TeamScheduleRecords teamScheduleRecords,
            JoinedScheduleQueries joined,
            ListScheduleOccurrences listScheduleOccurrences,
            @Value("${schedule.occurrences.max-range-days}") int maxRangeDays) {
        return new GlanceMyTeamSchedules(
                teamScheduleRecords, joined, listScheduleOccurrences, maxRangeDays, Clock.systemUTC());
    }

    @Bean
    FindUpcomingTeamSchedules findUpcomingTeamSchedules(
            TeamScheduleRecords teamScheduleRecords,
            ScheduleRepository schedules,
            ScheduleOccurrenceOverrides occurrenceOverrides,
            ScheduleMembers scheduleMembers) {
        return new FindUpcomingTeamSchedules(
                teamScheduleRecords, schedules, occurrenceOverrides, scheduleMembers, Clock.systemUTC());
    }

    /** 떠나는 사람의 일정 정리 — 모임을 잠근 트랜잭션 안에서 일정을 id 차례로 하나씩 잠그며 넘기고 지우고 뺀다. */
    @Bean
    DetachFromTeamSchedules detachFromTeamSchedules(
            TeamScheduleRecords teamScheduleRecords,
            ScheduleRepository schedules,
            ScheduleOccurrenceOverrides occurrenceOverrides,
            ScheduleMembers scheduleMembers,
            ShareLinks shareLinks,
            TeamScheduleOwners teamScheduleOwners,
            IncludeInTeamAnniversaries includeInTeamAnniversaries,
            TogetherChallenges together,
            TeamSchedulePushes teamSchedulePushes) {
        return new DetachFromTeamSchedules(
                teamScheduleRecords,
                schedules,
                occurrenceOverrides,
                scheduleMembers,
                shareLinks,
                teamScheduleOwners,
                includeInTeamAnniversaries,
                together::settleOpen,
                teamSchedulePushes,
                Clock.systemUTC());
    }

    @Bean
    HideTeamSchedules hideTeamSchedules(TeamScheduleRecords teamScheduleRecords) {
        return new HideTeamSchedules(teamScheduleRecords);
    }

    /** 모임에 들어온 사람을 그 모임의 기념일에 넣는다 — 기념일은 멤버 모두의 캘린더에 든다. */
    @Bean
    IncludeInTeamAnniversaries includeInTeamAnniversaries(
            TeamScheduleRecords teamScheduleRecords, ShareLinks shareLinks, BlockedPeople blockedPeople) {
        return new IncludeInTeamAnniversaries(teamScheduleRecords, shareLinks, blockedPeople, Clock.systemUTC());
    }

    /** 모임 일정 만들기. 일정·모임 칸·요청(기념일은 참여자)이 한 트랜잭션이다 — 유스케이스의 {@code @Transactional}. */
    @Bean
    CreateTeamSchedule createTeamSchedule(
            ScheduleRepository schedules,
            TeamDirectory teamDirectory,
            TeamScheduleRecords teamScheduleRecords,
            ShareLinks shareLinks,
            TeamSchedulePushes teamSchedulePushes,
            BlockedPeople blockedPeople,
            RecordScheduleEdit recordScheduleEdit) {
        return new CreateTeamSchedule(
                schedules,
                teamDirectory,
                teamScheduleRecords,
                shareLinks,
                teamSchedulePushes,
                blockedPeople,
                Clock.systemUTC(),
                recordScheduleEdit);
    }

    /** 코스를 함께 적은 모임 일정 만들기 — 일정·모임 칸·요청·코스가 한 트랜잭션이다. */
    @Bean
    CreateTeamItinerary createTeamItinerary(
            CreateTeamSchedule createTeamSchedule,
            AddCourseStops addCourseStops,
            PlatformTransactionManager transactionManager) {
        return new CreateTeamItinerary(createTeamSchedule, addCourseStops, new TransactionTemplate(transactionManager));
    }

    /** AI 대화에서 모임을 골라 요청한 제안의 모임 꼬리표 — AI 탭 모임 제안 목록과 같은 모임 꼬리표를 쓴다. */
    @Bean
    com.jaeychoi.omnime.app.api.controller.InviteCards inviteCards(OpenInvites openInvites) {
        return new com.jaeychoi.omnime.app.api.controller.InviteCards(openInvites);
    }

    @Bean
    com.jaeychoi.omnime.app.api.controller.AskedTeamTags askedTeamTags(
            TeamProposalDecisions teamProposalDecisions, ScheduleMembers scheduleMembers) {
        return new com.jaeychoi.omnime.app.api.controller.AskedTeamTags(
                teamProposalDecisions::activeTeamsOf, scheduleMembers::nicknamesOf);
    }

    /** 모임의 "AI가 찾은 일정" — 보기·모임 일정으로·무시. 제안 줄을 잠가 한 번만 처리한다. */
    @Bean
    TeamProposalDecisions teamProposalDecisions(
            ScheduleProposalRepository proposals,
            CreateTeamSchedule createTeamSchedule,
            TeamDirectory teamDirectory,
            ProposalOriginLookup proposalOriginLookup,
            PlatformTransactionManager transactionManager,
            Teams teams,
            AddCourseStops addCourseStops) {
        return new TeamProposalDecisions(
                proposals,
                createTeamSchedule,
                teamDirectory,
                proposalOriginLookup,
                new TransactionTemplate(transactionManager),
                teams,
                addCourseStops);
    }

    @Bean
    ListTeamSchedules listTeamSchedules(
            TeamScheduleQueries teamScheduleQueries,
            JoinedScheduleQueries joined,
            TeamScheduleRecords teamScheduleRecords,
            ScheduleMembers scheduleMembers,
            TeamDirectory teamDirectory) {
        return new ListTeamSchedules(
                teamScheduleQueries, joined, teamScheduleRecords, scheduleMembers, teamDirectory, Clock.systemUTC());
    }

    @Bean
    ListMyTeamRequests listMyTeamRequests(
            TeamScheduleQueries teamScheduleQueries,
            JoinedScheduleQueries joined,
            TeamScheduleRecords teamScheduleRecords,
            ScheduleMembers scheduleMembers,
            TeamDirectory teamDirectory) {
        return new ListMyTeamRequests(teamScheduleQueries, joined, teamScheduleRecords, scheduleMembers, teamDirectory);
    }

    /** AI 대화의 참여 답이 고를 요청 — 기다리는 것과 불참했지만 시작 전인 것. */
    @Bean
    ListAnswerableInvites listAnswerableInvites(
            TeamScheduleQueries teamScheduleQueries,
            JoinedScheduleQueries joined,
            TeamScheduleRecords teamScheduleRecords,
            ScheduleMembers scheduleMembers,
            TeamDirectory teamDirectory) {
        return new ListAnswerableInvites(
                teamScheduleQueries, joined, teamScheduleRecords, scheduleMembers, teamDirectory, Clock.systemUTC());
    }

    /** 일정 조율(시간 투표) 알림 — 물어봄·모두 답함·불참 처리·다시 알리기·확정·취소. 문구는 이 모듈에 있고 커밋된 뒤에 보낸다. */
    @Bean
    TeamTimePollPushes teamTimePollPushes(
            SendPushNotification sendPushNotification,
            ScheduleMembers scheduleMembers,
            TeamDirectory teamDirectory,
            UserRepository users,
            AfterCommit afterCommit) {
        return new TeamTimePollPushes(sendPushNotification, scheduleMembers, teamDirectory, users, afterCommit);
    }

    /** 시간 투표 만들기. 투표·물어본 사람·만든 사람의 칸이 한 트랜잭션이다 — 유스케이스의 {@code @Transactional}. */
    @Bean
    CreateTimePoll createTimePoll(
            TimePolls timePolls,
            TeamDirectory teamDirectory,
            TeamTimePollPushes teamTimePollPushes,
            BlockedPeople blockedPeople) {
        return new CreateTimePoll(timePolls, teamDirectory, teamTimePollPushes, blockedPeople, Clock.systemUTC());
    }

    /** 되는 시간 고르기. 투표 행을 잠그고, 마지막 답이면 같은 트랜잭션에서 마감하고 만든 사람에게 알린다. */
    @Bean
    AnswerTimePoll answerTimePoll(TimePolls timePolls, TeamTimePollPushes teamTimePollPushes) {
        return new AnswerTimePoll(timePolls, teamTimePollPushes, Clock.systemUTC());
    }

    @Bean
    RestoreTimePollAnswer restoreTimePollAnswer(TimePolls timePolls) {
        return new RestoreTimePollAnswer(timePolls, Clock.systemUTC());
    }

    /** 지금 마감. 투표 행을 잠그고 마감한 뒤 고르지 않은 사람에게 알린다. */
    @Bean
    CloseTimePoll closeTimePoll(TimePolls timePolls, TeamTimePollPushes teamTimePollPushes) {
        return new CloseTimePoll(timePolls, teamTimePollPushes, Clock.systemUTC());
    }

    /** 정하기. 투표 행 → 일정 차례로, 일정·모임 칸·응답 줄·투표 정함이 한 트랜잭션이다. */
    @Bean
    DecideTimePoll decideTimePoll(
            TimePolls timePolls, CreateTeamSchedule createTeamSchedule, TeamTimePollPushes teamTimePollPushes) {
        return new DecideTimePoll(timePolls, createTeamSchedule, teamTimePollPushes, Clock.systemUTC());
    }

    @Bean
    ChangeTimePollDeadline changeTimePollDeadline(TimePolls timePolls) {
        return new ChangeTimePollDeadline(timePolls, Clock.systemUTC());
    }

    /** 다시 알리기 — 하루 한 번. */
    @Bean
    RemindTimePoll remindTimePoll(TimePolls timePolls, TeamTimePollPushes teamTimePollPushes) {
        return new RemindTimePoll(timePolls, teamTimePollPushes, Clock.systemUTC());
    }

    /** 일정 조율 취소(그만 모으기). */
    @Bean
    CancelTimePoll cancelTimePoll(TimePolls timePolls, TeamTimePollPushes teamTimePollPushes) {
        return new CancelTimePoll(timePolls, teamTimePollPushes, Clock.systemUTC());
    }

    /** 시간 투표 상세 — 내 일정 빗금은 겹침과 같은 읽기다. */
    @Bean
    ViewTimePoll viewTimePoll(
            TimePolls timePolls,
            ScheduleMembers scheduleMembers,
            TeamDirectory teamDirectory,
            FindScheduleConflicts findScheduleConflicts) {
        return new ViewTimePoll(timePolls, scheduleMembers, teamDirectory, findScheduleConflicts);
    }

    @Bean
    ListTeamTimePolls listTeamTimePolls(
            TimePolls timePolls,
            ScheduleMembers scheduleMembers,
            TeamDirectory teamDirectory,
            BlockedPeople blockedPeople) {
        return new ListTeamTimePolls(timePolls, scheduleMembers, teamDirectory, blockedPeople, Clock.systemUTC());
    }

    /** 고른 멤버 투표에 참여 신청 — 승인 없이 바로 물어본 사람이 된다(정함 Q-S1). */
    @Bean
    ApplyTimePoll applyTimePoll(TimePolls timePolls, TeamDirectory teamDirectory, BlockedPeople blockedPeople) {
        return new ApplyTimePoll(timePolls, teamDirectory, blockedPeople);
    }

    /** 모임의 사람·수명이 바뀔 때 시간 투표를 맞춘다 — 모임 쪽 창구({@link ScheduleSideTeamSchedules})가 부른다. */
    @Bean
    AdjustTimePollsToTeam adjustTimePollsToTeam(
            TimePolls timePolls, TeamTimePollPushes teamTimePollPushes, BlockedPeople blockedPeople) {
        return new AdjustTimePollsToTeam(timePolls, teamTimePollPushes, blockedPeople, Clock.systemUTC());
    }

    /** 시간 투표 정기 작업의 한 줄 — 줄마다 트랜잭션 하나다(유스케이스의 {@code @Transactional}). */
    @Bean
    AdvanceTimePoll advanceTimePoll(TimePolls timePolls, TeamTimePollPushes teamTimePollPushes) {
        return new AdvanceTimePoll(timePolls, teamTimePollPushes, Clock.systemUTC());
    }

    /** 시간 투표 정기 작업 — 마감·닫기·확정해 주세요. 줄은 {@link AdvanceTimePoll}이 따로 트랜잭션에서 처리한다. */
    @Bean
    AdvanceTimePolls advanceTimePolls(TimePolls timePolls, AdvanceTimePoll advanceTimePoll) {
        return new AdvanceTimePolls(timePolls, advanceTimePoll, Clock.systemUTC());
    }

    @Bean
    ListMyTimePollRequests listMyTimePollRequests(
            TimePolls timePolls, ScheduleMembers scheduleMembers, TeamDirectory teamDirectory) {
        return new ListMyTimePollRequests(timePolls, scheduleMembers, teamDirectory);
    }

    @Bean
    AnswerTeamInvite answerTeamInvite(
            ResolveScheduleAccess resolveScheduleAccess,
            ShareLinks shareLinks,
            TeamScheduleRecords teamScheduleRecords,
            TeamDirectory teamDirectory,
            TeamSchedulePushes teamSchedulePushes) {
        return new AnswerTeamInvite(
                resolveScheduleAccess,
                shareLinks,
                teamScheduleRecords,
                teamDirectory,
                teamSchedulePushes,
                Clock.systemUTC());
    }

    @Bean
    ApplyToTeamSchedule applyToTeamSchedule(
            ResolveScheduleAccess resolveScheduleAccess,
            ScheduleRepository schedules,
            ShareLinks shareLinks,
            TeamScheduleRecords teamScheduleRecords,
            TeamDirectory teamDirectory,
            TeamSchedulePushes teamSchedulePushes) {
        return new ApplyToTeamSchedule(
                resolveScheduleAccess,
                schedules,
                shareLinks,
                teamScheduleRecords,
                teamDirectory,
                teamSchedulePushes,
                Clock.systemUTC());
    }

    /** 관심 없음·다시 보기 — 내 줄만 쓰고 알리지 않는다. */
    @Bean
    DismissTeamSchedule dismissTeamSchedule(
            ResolveScheduleAccess resolveScheduleAccess,
            ShareLinks shareLinks,
            TeamScheduleRecords teamScheduleRecords,
            TeamDirectory teamDirectory) {
        return new DismissTeamSchedule(
                resolveScheduleAccess, shareLinks, teamScheduleRecords, teamDirectory, Clock.systemUTC());
    }

    @Bean
    DecideTeamApplication decideTeamApplication(
            ResolveScheduleAccess resolveScheduleAccess,
            ShareLinks shareLinks,
            TeamScheduleRecords teamScheduleRecords,
            TeamDirectory teamDirectory,
            TeamSchedulePushes teamSchedulePushes) {
        return new DecideTeamApplication(
                resolveScheduleAccess,
                shareLinks,
                teamScheduleRecords,
                teamDirectory,
                teamSchedulePushes,
                Clock.systemUTC());
    }

    @Bean
    AnswerTeamReconfirm answerTeamReconfirm(
            ResolveScheduleAccess resolveScheduleAccess,
            ShareLinks shareLinks,
            TeamScheduleRecords teamScheduleRecords,
            TeamDirectory teamDirectory,
            DeleteOrLeaveSchedule deleteOrLeaveSchedule,
            TogetherChallenges together) {
        return new AnswerTeamReconfirm(
                resolveScheduleAccess,
                shareLinks,
                teamScheduleRecords,
                teamDirectory,
                deleteOrLeaveSchedule,
                together::settleOpen,
                Clock.systemUTC());
    }

    /** 답 없이 그 시각이 지난 모임 일정 응답 닫기 — {@code TeamScheduleRequestWorker}가 부른다. */
    @Bean
    ExpireTeamScheduleRequests expireTeamScheduleRequests(
            TeamScheduleRecords teamScheduleRecords,
            ScheduleRepository schedules,
            ScheduleOccurrenceOverrides occurrenceOverrides) {
        return new ExpireTeamScheduleRequests(teamScheduleRecords, schedules, occurrenceOverrides, Clock.systemUTC());
    }

    @Bean
    RejoinTeamAnniversary rejoinTeamAnniversary(
            ResolveScheduleAccess resolveScheduleAccess,
            ShareLinks shareLinks,
            TeamScheduleRecords teamScheduleRecords,
            TeamDirectory teamDirectory) {
        return new RejoinTeamAnniversary(
                resolveScheduleAccess, shareLinks, teamScheduleRecords, teamDirectory, Clock.systemUTC());
    }

    @Bean
    ViewTeamScheduleResponses viewTeamScheduleResponses(
            ResolveScheduleAccess resolveScheduleAccess,
            ScheduleMembers scheduleMembers,
            TeamScheduleRecords teamScheduleRecords) {
        return new ViewTeamScheduleResponses(resolveScheduleAccess, scheduleMembers, teamScheduleRecords);
    }

    @Bean
    TeamScheduleBadges teamScheduleBadges(
            TeamScheduleRecords teamScheduleRecords,
            TeamDirectory teamDirectory,
            ScheduleShifts scheduleShifts,
            ShiftOvertimes shiftOvertimes) {
        return new TeamScheduleBadges(teamScheduleRecords, teamDirectory, scheduleShifts, shiftOvertimes);
    }

    /** 모임 일정의 "참여자도 수정할 수 있어요" 바꾸기. 주인만. */
    @Bean
    ChangeParticipantsCanEdit changeParticipantsCanEdit(
            ResolveScheduleAccess resolveScheduleAccess,
            TeamScheduleRecords teamScheduleRecords,
            RecordScheduleEdit recordScheduleEdit) {
        return new ChangeParticipantsCanEdit(resolveScheduleAccess, teamScheduleRecords, recordScheduleEdit);
    }

    /** 모임 일정의 성격 바꾸기. 정리 규칙은 개인 종류의 성격 바꾸기와 같은 것을 쓴다. */
    @Bean
    ChangeTeamScheduleType changeTeamScheduleType(
            ResolveScheduleAccess resolveScheduleAccess,
            TeamScheduleRecords teamScheduleRecords,
            ScheduleRepository schedules,
            ScheduleSteps steps,
            CourseStops courseStops,
            TeamScheduleChanges teamScheduleChanges,
            RecordScheduleEdit recordScheduleEdit,
            PlatformTransactionManager transactionManager) {
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        return new ChangeTeamScheduleType(
                resolveScheduleAccess,
                teamScheduleRecords,
                schedules,
                new ScheduleCategoryTypeChangePlan(schedules, steps, transactions, courseStops::count),
                transactions,
                teamScheduleChanges,
                recordScheduleEdit);
    }

    /** 일정 쪽이 모임에 묻는 창구 — 멤버·모임장·모임 상태·이름. 일정 도메인은 모임 도메인을 모른다. */
    @Bean
    TeamDirectory teamDirectory(Teams teams) {
        return new StoredTeamDirectory(teams);
    }

    /** 모임 알림. 문구는 이 모듈에 있고 커밋된 뒤에 보낸다 — 모임 도메인은 알림 도메인을 모른다. */
    @Bean
    TeamEvents teamEvents(
            SendPushNotification sendPushNotification,
            ScheduleMembers scheduleMembers,
            UserRepository users,
            TeamAllowances teamAllowances,
            AfterCommit afterCommit) {
        return new TeamPushes(sendPushNotification, scheduleMembers, users, teamAllowances, afterCommit);
    }

    /** 초대 코드 열쇠. 비었거나 짧으면 기동에서 멈춘다. */
    @Bean
    InviteCodeDigest inviteCodeDigest(TeamProperties team) {
        return team.inviteCodeDigest();
    }

    @Bean
    CreateTeam createTeam(Teams teams, TeamAllowances teamAllowances, InviteCodeDigest inviteCodeDigest) {
        return new CreateTeam(teams, teamAllowances, inviteCodeDigest, Clock.systemUTC());
    }

    @Bean
    GetTeam getTeam(Teams teams, TeamAllowances teamAllowances, TeamSchedules teamSchedules) {
        return new GetTeam(teams, teamAllowances, teamSchedules);
    }

    @Bean
    ListMyTeams listMyTeams(Teams teams, TeamAllowances teamAllowances, TeamSchedules teamSchedules) {
        return new ListMyTeams(teams, teamAllowances, teamSchedules);
    }

    @Bean
    EditTeam editTeam(Teams teams, TeamAllowances teamAllowances, TeamSchedules teamSchedules, TeamEvents teamEvents) {
        return new EditTeam(teams, teamAllowances, teamSchedules, teamEvents, Clock.systemUTC());
    }

    @Bean
    DeleteTeam deleteTeam(Teams teams, TeamSchedules teamSchedules, TeamEvents teamEvents) {
        return new DeleteTeam(teams, teamSchedules, teamEvents, Clock.systemUTC());
    }

    @Bean
    RestoreTeam restoreTeam(
            Teams teams,
            TeamAllowances teamAllowances,
            TeamSchedules teamSchedules,
            TeamEvents teamEvents,
            TeamIntegrations teamIntegrations) {
        return new RestoreTeam(teams, teamAllowances, teamSchedules, teamEvents, teamIntegrations, Clock.systemUTC());
    }

    @Bean
    LeaveTeam leaveTeam(Teams teams, TeamSchedules teamSchedules, TeamEvents teamEvents) {
        return new LeaveTeam(teams, teamSchedules, teamEvents, Clock.systemUTC());
    }

    /** 나가기 전 미리 보기 — 나가기와 같은 갈래로 가르고, 일정에 생길 일을 일정 쪽에 묻는다. */
    @Bean
    PreviewLeaveTeam previewLeaveTeam(Teams teams, TeamSchedules teamSchedules) {
        return new PreviewLeaveTeam(teams, teamSchedules);
    }

    @Bean
    ListTeamMembers listTeamMembers(Teams teams) {
        return new ListTeamMembers(teams);
    }

    @Bean
    KickTeamMember kickTeamMember(Teams teams, TeamSchedules teamSchedules, TeamEvents teamEvents) {
        return new KickTeamMember(teams, teamSchedules, teamEvents, Clock.systemUTC());
    }

    @Bean
    TransferTeamOwnership transferTeamOwnership(Teams teams, TeamEvents teamEvents, TeamIntegrations teamIntegrations) {
        return new TransferTeamOwnership(teams, teamEvents, teamIntegrations, Clock.systemUTC());
    }

    @Bean
    GetTeamInvite getTeamInvite(Teams teams, TeamAllowances teamAllowances) {
        return new GetTeamInvite(teams, teamAllowances, Clock.systemUTC());
    }

    @Bean
    RenewTeamInvite renewTeamInvite(Teams teams, TeamAllowances teamAllowances, InviteCodeDigest inviteCodeDigest) {
        return new RenewTeamInvite(teams, teamAllowances, inviteCodeDigest, Clock.systemUTC());
    }

    @Bean
    RevokeTeamInvite revokeTeamInvite(Teams teams) {
        return new RevokeTeamInvite(teams, Clock.systemUTC());
    }

    /** 미리보기와 들어가기는 같은 틀린 코드 세기를 본다 — 미리보기로 코드를 맞혀 보는 길을 막는다. */
    @Bean
    ResolveTeamInvite resolveTeamInvite(
            Teams teams,
            TeamAllowances teamAllowances,
            InviteCodeDigest inviteCodeDigest,
            InviteCodeAttempts inviteCodeAttempts,
            TeamSchedules teamSchedules,
            InviteBlocks inviteBlocks) {
        return new ResolveTeamInvite(
                teams,
                teamAllowances,
                inviteCodeDigest,
                inviteCodeAttempts,
                teamSchedules,
                inviteBlocks,
                Clock.systemUTC());
    }

    @Bean
    JoinTeam joinTeam(
            Teams teams,
            TeamAllowances teamAllowances,
            InviteCodeDigest inviteCodeDigest,
            InviteCodeAttempts inviteCodeAttempts,
            TeamEvents teamEvents,
            TeamSchedules teamSchedules,
            InviteBlocks inviteBlocks) {
        return new JoinTeam(
                teams,
                teamAllowances,
                inviteCodeDigest,
                inviteCodeAttempts,
                teamEvents,
                teamSchedules,
                inviteBlocks,
                Clock.systemUTC());
    }

    @Bean
    ListJoinRequests listJoinRequests(Teams teams) {
        return new ListJoinRequests(teams);
    }

    @Bean
    AcceptJoinRequest acceptJoinRequest(
            Teams teams, TeamAllowances teamAllowances, TeamEvents teamEvents, TeamSchedules teamSchedules) {
        return new AcceptJoinRequest(teams, teamAllowances, teamEvents, teamSchedules, Clock.systemUTC());
    }

    @Bean
    DeclineJoinRequest declineJoinRequest(Teams teams, TeamEvents teamEvents) {
        return new DeclineJoinRequest(teams, teamEvents, Clock.systemUTC());
    }

    @Bean
    CancelJoinRequest cancelJoinRequest(Teams teams) {
        return new CancelJoinRequest(teams, Clock.systemUTC());
    }

    @Bean
    ListTeamsBlockingWithdrawal listTeamsBlockingWithdrawal(Teams teams) {
        return new ListTeamsBlockingWithdrawal(teams);
    }

    /** 곧 끝남 알림·끝나는 날·완전 삭제. {@code TeamLifecycleWorker}가 회차마다 부른다. */
    @Bean
    AdvanceTeamLifecycle advanceTeamLifecycle(
            Teams teams,
            TeamSchedules teamSchedules,
            TeamEvents teamEvents,
            TeamIntegrations teamIntegrations,
            TeamProperties team) {
        return new AdvanceTeamLifecycle(
                teams,
                teamSchedules,
                teamEvents,
                teamIntegrations,
                team.lifecycle().endingNoticeLead(),
                Clock.systemUTC());
    }

    @Bean
    CreateShareLink createShareLink(
            ResolveScheduleAccess scheduleAccess, ShareLinks shareLinks, SharingAllowances sharingAllowances) {
        return new CreateShareLink(scheduleAccess, shareLinks, sharingAllowances, Clock.systemUTC());
    }

    @Bean
    PreviewShareLink previewShareLink(
            ShareLinks shareLinks,
            ScheduleRepository schedules,
            ScheduleMembers scheduleMembers,
            SharingAllowances sharingAllowances,
            BlockedPeople blockedPeople) {
        return new PreviewShareLink(
                shareLinks, schedules, scheduleMembers, sharingAllowances, blockedPeople, Clock.systemUTC());
    }

    @Bean
    AcceptShareLink acceptShareLink(
            ShareLinks shareLinks, SharingAllowances sharingAllowances, BlockedPeople blockedPeople) {
        return new AcceptShareLink(shareLinks, sharingAllowances, blockedPeople, Clock.systemUTC());
    }

    @Bean
    ManageScheduleMembers manageScheduleMembers(
            ResolveScheduleAccess scheduleAccess,
            ShareLinks shareLinks,
            SharingAllowances sharingAllowances,
            TogetherChallenges together) {
        return new ManageScheduleMembers(scheduleAccess, shareLinks, sharingAllowances, together::settleOpen);
    }

    @Bean
    StopSharing stopSharing(ResolveScheduleAccess scheduleAccess, ShareLinks shareLinks, TogetherChallenges together) {
        return new StopSharing(scheduleAccess, shareLinks, together::settleOpen);
    }

    @Bean
    ListMySharing listMySharing(MySharing mySharing, ScheduleRepository schedules, ScheduleMembers scheduleMembers) {
        return new ListMySharing(mySharing, schedules, scheduleMembers, Clock.systemUTC());
    }

    @Bean
    EditShareLink editShareLink(
            ResolveScheduleAccess scheduleAccess, ShareLinks shareLinks, SharingAllowances sharingAllowances) {
        return new EditShareLink(scheduleAccess, shareLinks, sharingAllowances, Clock.systemUTC());
    }

    @Bean
    RevokeShareLink revokeShareLink(ResolveScheduleAccess scheduleAccess, ShareLinks shareLinks) {
        return new RevokeShareLink(scheduleAccess, shareLinks, Clock.systemUTC());
    }

    @Bean
    GetScheduleSharing getScheduleSharing(
            ResolveScheduleAccess scheduleAccess,
            ScheduleMembers scheduleMembers,
            ShareLinks shareLinks,
            SharingAllowances sharingAllowances) {
        return new GetScheduleSharing(
                scheduleAccess, scheduleMembers, shareLinks, sharingAllowances, Clock.systemUTC());
    }

    /**
     * 목록 유스케이스에만 주는 저장소 — 소유한 일정에 함께하는 일정을 더해 읽는다. 쓰기와 AI 대상 찾기는 원래 저장소를 받아
     * 함께하는 일정에 닿지 않는다.
     */
    private static ScheduleRepository withJoined(
            ScheduleRepository schedules, JoinedScheduleQueries joined, ScheduleMembers scheduleMembers) {
        return new SchedulesWithJoined(schedules, joined, scheduleMembers, TodoCategoryIds.typeNames());
    }

    @Bean
    ListScheduleSteps listScheduleSteps(ScheduleSteps steps, ScheduleStepChecks stepChecks) {
        return new ListScheduleSteps(steps, stepChecks);
    }

    @Bean
    ListScheduleCompletions listScheduleCompletions(ScheduleCompletions completions) {
        return new ListScheduleCompletions(completions);
    }

    @Bean
    ListCategories listCategories(ScheduleCategoryRepository categories, CategoryUsage categoryUsage) {
        return new ListCategories(categories, categoryUsage);
    }

    @Bean
    RecommendCategory recommendCategory(ScheduleCategoryRepository categories, CategoryUsage categoryUsage) {
        return new RecommendCategory(categories, categoryUsage);
    }

    @Bean
    CategoryUsage categoryUsage(ScheduleRepository schedules) {
        return new ScheduleCategoryUsage(schedules);
    }

    @Bean
    CategoryTypeChangePlan categoryTypeChangePlan(
            ScheduleRepository schedules,
            ScheduleSteps steps,
            CourseStops courseStops,
            PlatformTransactionManager transactionManager) {
        return new ScheduleCategoryTypeChangePlan(
                schedules, steps, new TransactionTemplate(transactionManager), courseStops::count);
    }

    @Bean
    ChangeCategoryType changeCategoryType(ScheduleCategoryRepository categories, CategoryTypeChangePlan plan) {
        return new ChangeCategoryType(categories, plan);
    }

    @Bean
    PreviewCategoryTypeChange previewCategoryTypeChange(
            ScheduleCategoryRepository categories, CategoryTypeChangePlan plan) {
        return new PreviewCategoryTypeChange(categories, plan);
    }

    @Bean
    CategoryLimit categoryLimit(ResolveUserPlan plans) {
        return new PlanCategoryLimit(plans);
    }

    @Bean
    CreateCategory createCategory(ScheduleCategoryRepository categories, CategoryLimit categoryLimit) {
        return new CreateCategory(categories, categoryLimit);
    }

    @Bean
    SharedCategoryColor sharedCategoryColor(SharedCategoryColors colors) {
        return new SharedCategoryColor(colors);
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
    GetAssetReadUrl getAssetReadUrl(
            AssetRepository assets, AssetStorage assetStorage, AssetReadUrlCache assetReadUrls) {
        return new GetAssetReadUrl(assets, assetStorage, assetReadUrls);
    }

    @Bean
    ListIntegrationProviders listIntegrationProviders(IntegrationProviderRepository providers) {
        return new ListIntegrationProviders(providers);
    }

    @Bean
    GetCalendarSyncIdentity getCalendarSyncIdentity(
            CalendarSyncIdentityRepository identities, CalendarSyncSecretGenerator secrets) {
        return new GetCalendarSyncIdentity(identities, secrets);
    }

    /** {@code domain:integration}이 캘린더 동기화를 끌 때 일정의 짝을 읽고 푸는 자리. 소유한 일정만 다룬다. */
    @Bean
    SyncedSchedulePairs syncedSchedulePairs(ExternalCalendarPairs pairs) {
        return new OwnedSyncedSchedulePairs(pairs);
    }

    @Bean
    ListSyncedSchedulePairs listSyncedSchedulePairs(
            IntegrationProviderRepository providers, SyncedSchedulePairs schedules) {
        return new ListSyncedSchedulePairs(providers, schedules);
    }

    @Bean
    GetCalendarSyncState getCalendarSyncState(
            IntegrationProviderRepository providers, CalendarSyncStateRepository states) {
        return new GetCalendarSyncState(providers, states);
    }

    /** 끈 시각은 서버 시각이다. 트랜잭션 경계는 유스케이스의 {@code @Transactional}이 긋는다 — 이 빈이 그 프록시가 된다. */
    @Bean
    DisconnectCalendarSync disconnectCalendarSync(
            IntegrationProviderRepository providers,
            SyncedSchedulePairs schedules,
            CalendarSyncLinkRepository links,
            CalendarSyncStateRepository states) {
        return new DisconnectCalendarSync(providers, schedules, links, states, Clock.systemUTC());
    }

    /** 서버가 외부 캘린더에서 가져온 일정을 만들고 고치고 지운다. 사용자 경로와 나뉜 입구다. */
    @Bean
    SyncImportedSchedules syncImportedSchedules(ScheduleRepository schedules) {
        return new SyncImportedSchedules(schedules);
    }

    @Bean
    ImportedEventWriter importedEventWriter(
            SyncImportedSchedules syncImportedSchedules,
            @Value("${integration.calendar-import.fallback-timezone}") ZoneId fallbackTimezone) {
        return new ImportedScheduleWriter(syncImportedSchedules, fallbackTimezone);
    }

    @Bean
    SyncCalendarAccount syncCalendarAccount(
            CalendarAccountRepository accounts,
            CalendarSyncLinkRepository links,
            ExternalCalendarReader reader,
            ImportedEventWriter writer,
            @Value("${integration.calendar-import.claim-ttl}") Duration claimTtl,
            @Value("${integration.calendar-import.manual-cooldown}") Duration manualCooldown,
            @Value("${integration.calendar-import.lookback}") Duration lookback) {
        return new SyncCalendarAccount(
                accounts, links, reader, writer, claimTtl, manualCooldown, lookback, Clock.systemUTC());
    }

    /** 다시 부르는 간격은 요금제가 정한다. 설정에 한 값으로 두면 무료와 구독이 같은 주기로 돈다. */
    @Bean
    CalendarImportCadence calendarImportCadence(ResolveUserPlan resolveUserPlan, PlanCatalog planCatalog) {
        return new PlanCalendarImportCadence(resolveUserPlan, planCatalog);
    }

    @Bean
    SyncDueCalendarAccounts syncDueCalendarAccounts(
            CalendarAccountRepository accounts,
            SyncCalendarAccount syncCalendarAccount,
            CalendarImportCadence calendarImportCadence,
            @Value("${integration.calendar-import.batch-size}") int batchSize) {
        return new SyncDueCalendarAccounts(
                accounts, syncCalendarAccount, calendarImportCadence, batchSize, Clock.systemUTC());
    }

    /**
     * 가져오는 제공자는 지금 네이버 예약 하나다. 예약 캘린더를 고르는 낱말이 설정인 이유는 네이버가 이름을
     * 바꾸는 날 배포 없이 맞추기 위해서다.
     */
    @Bean
    ConnectCalendarAccount connectCalendarAccount(
            IntegrationProviderRepository providers,
            CalendarAccountRepository accounts,
            ExternalCalendarReader reader,
            SyncCalendarAccount syncCalendarAccount,
            @Value("${integration.calendar-import.naver.calendar-name-keywords}") List<String> naverKeywords) {
        return new ConnectCalendarAccount(
                providers,
                accounts,
                reader,
                syncCalendarAccount,
                List.of(new CalendarImportSource("naver_calendar", naverKeywords)),
                Clock.systemUTC());
    }

    @Bean
    GetCalendarAccount getCalendarAccount(CalendarAccountRepository accounts) {
        return new GetCalendarAccount(accounts);
    }

    @Bean
    DisconnectCalendarAccount disconnectCalendarAccount(
            CalendarAccountRepository accounts, CalendarSyncLinkRepository links, ImportedEventWriter writer) {
        return new DisconnectCalendarAccount(accounts, links, writer);
    }

    @Bean
    StartIntegrationAuthorization startIntegrationAuthorization(
            IntegrationProviderRepository providers,
            AuthorizationRequestStore authorizationRequests,
            AuthorizationStateGenerator states,
            IntegrationOAuthGateway oauth,
            IntegrationConnectionRepository connections,
            IntegrationQuota integrationQuota,
            IntegrationTeams integrationTeams,
            @Value("${integration.state-ttl}") Duration stateTtl) {
        return new StartIntegrationAuthorization(
                providers,
                authorizationRequests,
                states,
                oauth,
                connections,
                integrationQuota,
                integrationTeams,
                stateTtl,
                Clock.systemUTC());
    }

    /** 상한을 아는 곳은 여기 하나다. 연동을 늘리는 자리와 사용량을 보여 주는 자리가 같은 값을 본다. */
    @Bean
    IntegrationQuota integrationQuota(IntegrationConnectionRepository connections, ResolveUserPlan plans) {
        return new IntegrationQuota(
                connections, (UserLimit) userId -> plans.of(userId).limits().maxIntegrations());
    }

    /** 방 선택을 저장하는 자리와 사용량을 보여 주는 자리가 같은 값을 본다. */
    @Bean
    IntegrationRoomQuota integrationRoomQuota(ResolveUserPlan plans) {
        return new IntegrationRoomQuota(
                (UserLimit) userId -> plans.of(userId).limits().maxRoomsPerIntegration());
    }

    @Bean
    CompleteIntegrationAuthorization completeIntegrationAuthorization(
            IntegrationProviderRepository providers,
            AuthorizationRequestStore authorizationRequests,
            IntegrationOAuthGateway oauth,
            IntegrationAccountLookup accounts,
            IntegrationConnectionRepository connections,
            IntegrationQuota integrationQuota,
            IntegrationTeams integrationTeams) {
        return new CompleteIntegrationAuthorization(
                providers,
                authorizationRequests,
                oauth,
                accounts,
                connections,
                integrationQuota,
                integrationTeams,
                Clock.systemUTC());
    }

    /** 연동 쪽이 모임에 묻는 창구 — 모임장 확인과 붙이기의 잠금(사용자 → 모임). */
    @Bean
    IntegrationTeams integrationTeams(Teams teams) {
        return new TeamSideIntegrationTeams(teams);
    }

    @Bean
    ListTeamIntegrations listTeamIntegrations(
            IntegrationTeams integrationTeams,
            IntegrationConnectionRepository connections,
            IntegrationRoomRepository rooms,
            IntegrationQuota integrationQuota,
            IntegrationRoomQuota integrationRoomQuota) {
        return new ListTeamIntegrations(
                integrationTeams, connections, rooms, integrationQuota, integrationRoomQuota, Clock.systemUTC());
    }

    @Bean
    RefreshTeamIntegration refreshTeamIntegration(
            IntegrationTeams integrationTeams,
            IntegrationConnectionRepository connections,
            RefreshIntegrationConnection refreshIntegrationConnection) {
        return new RefreshTeamIntegration(integrationTeams, connections, refreshIntegrationConnection);
    }

    /** 모임 수명(넘기기·종료·되살리기·완전 삭제)이 연동에 미치는 일. 모임 쪽 창구로 꽂는다. */
    @Bean
    DetachTeamIntegrations detachTeamIntegrations(
            IntegrationConnectionRepository connections,
            PolledRoomRepository polledRooms,
            DisconnectIntegration disconnectIntegration,
            AfterCommit afterCommit,
            PlatformTransactionManager transactionManager) {
        // 커밋 뒤 콜백 안의 쓰기는 이미 커밋된 트랜잭션에 "참여"해 저장되지 않는다(Spring 문서). 줄 지우기가 남도록 새 트랜잭션에서 한다.
        TransactionTemplate separate = new TransactionTemplate(transactionManager);
        separate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        AfterCommit inItsOwnTransaction =
                action -> afterCommit.run(() -> separate.executeWithoutResult(status -> action.run()));
        return new DetachTeamIntegrations(
                connections, polledRooms, disconnectIntegration, inItsOwnTransaction, Clock.systemUTC());
    }

    @Bean
    TeamIntegrations teamIntegrations(DetachTeamIntegrations detachTeamIntegrations) {
        return new IntegrationSideTeamIntegrations(detachTeamIntegrations);
    }

    @Bean
    RefreshIntegrationConnection refreshIntegrationConnection(
            IntegrationConnectionRepository connections,
            IntegrationOAuthGateway oauth,
            @Value("${integration.refresh-leeway}") Duration refreshLeeway) {
        return new RefreshIntegrationConnection(connections, oauth, refreshLeeway, Clock.systemUTC());
    }

    /**
     * 지연 갱신만으로는 조용한 연동이 조용히 죽는다. 여유 시간이 요청 경로(5분)보다 훨씬 긴 이유는
     * 제공자가 몇 시간 흔들려도 만료 전에 다시 시도할 수 있어야 하기 때문이고, 그 값이 대상을 고르는
     * 창이면서 갱신 판단의 기준이기도 하다 — 둘이 다르면 골라 놓고 아무것도 하지 않는 회차가 돈다.
     */
    @Bean
    TouchIntegrationConnections touchIntegrationConnections(
            IntegrationConnectionRepository connections,
            RefreshIntegrationConnection refreshIntegrationConnection,
            IntegrationTokenTouchLock integrationTokenTouchLock,
            @Value("${integration.token-touch.leeway}") Duration touchLeeway,
            @Value("${integration.token-touch.batch-size}") int batchSize,
            @Value("${integration.token-touch.lock-ttl}") Duration lockTtl) {
        return new TouchIntegrationConnections(
                connections,
                refreshIntegrationConnection,
                integrationTokenTouchLock,
                touchLeeway,
                batchSize,
                lockTtl,
                Clock.systemUTC());
    }

    @Bean
    DisconnectIntegration disconnectIntegration(
            IntegrationConnectionRepository connections,
            IntegrationOAuthGateway oauth,
            IntegrationTeams integrationTeams,
            RefreshIntegrationConnection refreshIntegrationConnection,
            MessageSubscriptionRepository subscriptions,
            ObjectProvider<MessageSubscriptionGateway> subscriptionGateways) {
        return new DisconnectIntegration(
                connections,
                oauth,
                integrationTeams,
                refreshIntegrationConnection,
                subscriptions,
                subscriptionGateways.stream().toList());
    }

    @Bean
    ListIntegrationRooms listIntegrationRooms(
            IntegrationConnectionRepository connections,
            IntegrationRoomRepository rooms,
            IntegrationRoomLookup roomLookup,
            RefreshIntegrationConnection refresh,
            IntegrationTeams integrationTeams) {
        return new ListIntegrationRooms(connections, rooms, roomLookup, refresh, integrationTeams);
    }

    @Bean
    ListSelectedIntegrationRooms listSelectedIntegrationRooms(
            IntegrationConnectionRepository connections,
            IntegrationRoomRepository rooms,
            IntegrationTeams integrationTeams) {
        return new ListSelectedIntegrationRooms(connections, rooms, integrationTeams);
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
            IntegrationRoomQuota integrationRoomQuota,
            IntegrationRoomRepository rooms,
            IntegrationConnectionRepository connections,
            RefreshIntegrationConnection refreshIntegrationConnection,
            MessageSubscriptionRepository subscriptions,
            ObjectProvider<MessageSubscriptionGateway> subscriptionGateways,
            PolledRoomRepository polledRooms,
            IntegrationTeams integrationTeams) {
        return new ReplaceIntegrationRooms(
                listIntegrationRooms,
                integrationRoomQuota,
                rooms,
                connections,
                refreshIntegrationConnection,
                subscriptions,
                subscriptionGateways.stream().toList(),
                polledRooms,
                integrationTeams);
    }

    /** 방을 다시 읽는 간격은 요금제가 정한다. 무료 2시간, 구독 30분. */
    @Bean
    IntegrationPollCadence integrationPollCadence(ResolveUserPlan resolveUserPlan) {
        return new PlanIntegrationPollCadence(resolveUserPlan);
    }

    /**
     * 글을 읽는 어댑터({@link RoomPostReader})가 올라와 있는 제공자만 주기적으로 읽는다. 지금은 네이버 밴드 하나다 —
     * 어댑터를 빈으로 더하는 것만으로 이 유스케이스가 그 제공자를 집어 든다.
     */
    @Bean
    PollDueRooms pollDueRooms(
            ObjectProvider<RoomPostReader> readers,
            PolledRoomRepository polledRooms,
            IntegrationConnectionRepository connections,
            RefreshIntegrationConnection refreshIntegrationConnection,
            IntegrationPollCadence integrationPollCadence,
            @Value("${integration.poll.batch-size}") int batchSize,
            @Value("${integration.poll.claim-ttl}") Duration claimTtl,
            @Value("${integration.poll.max-pages}") int maxPages,
            @Value("${integration.poll.stop-after-unchanged}") int stopAfterUnchanged,
            @Value("${integration.poll.max-backoff}") Duration maxBackoff) {
        return new PollDueRooms(
                readers.stream().toList(),
                polledRooms,
                connections,
                refreshIntegrationConnection,
                integrationPollCadence,
                new PollDueRooms.Settings(batchSize, claimTtl, maxPages, stopAfterUnchanged, maxBackoff),
                Clock.systemUTC());
    }

    @Bean
    DispatchPolledMessages dispatchPolledMessages(
            PolledMessageOutbox outbox,
            MessageScreeningGateway screening,
            @Value("${integration.poll.dispatch-batch-size}") int batchSize) {
        return new DispatchPolledMessages(outbox, screening, batchSize);
    }

    @Bean
    PrunePolledRooms prunePolledRooms(
            PolledRoomRepository polledRooms, @Value("${integration.poll.seen-retention}") Duration seenRetention) {
        return new PrunePolledRooms(polledRooms, seenRetention, Clock.systemUTC());
    }

    /**
     * 제공자별 수신 어댑터가 붙는 자리. 어댑터가 올라와 있지 않은 provider의 이벤트는 받지 않는다 —
     * 404다. 어댑터를 빈으로 더하는 것만으로 이 유스케이스가 그것을 집어 든다.
     */
    @Bean
    ReceiveIntegrationMessage receiveIntegrationMessage(
            ObjectProvider<InboundEventGateway> inboundEventGateways,
            IntegrationConnectionRepository connections,
            RefreshIntegrationConnection refreshIntegrationConnection,
            SeenMessageMemory seenMessageMemory,
            MessageScreeningGateway messageScreeningGateway) {
        return new ReceiveIntegrationMessage(
                inboundEventGateways.stream().toList(),
                connections,
                refreshIntegrationConnection,
                seenMessageMemory,
                messageScreeningGateway,
                Clock.systemUTC());
    }

    /**
     * 기준 문장은 테이블에 있고 이 유스케이스가 이고 다닌다. 부르는 자리는 선별 워커 하나다 —
     * 수신 경로는 판정하지 않고 대기열에 싣기만 한다.
     */
    @Bean
    ScreenMessageRelevance screenMessageRelevance(
            RelevanceAnchorRepository anchors,
            EmbeddingGateway embeddings,
            @Value("${interpretation.screening.interpret-threshold}") float interpretThreshold,
            @Value("${interpretation.screening.anchor-refresh-interval}") Duration anchorRefreshInterval) {
        return new ScreenMessageRelevance(
                anchors, embeddings, interpretThreshold, anchorRefreshInterval, Clock.systemUTC());
    }

    /**
     * {@code domain:integration}과 {@code domain:interpretation}을 엮는 자리는 워커다. 이쪽은 통과한
     * 것만 저장하고, 무엇을 기준으로 가르는지는 저쪽 모듈과 그 테이블에 있다.
     */
    @Bean
    StoreScreenedMessage storeScreenedMessage(
            ReceivedMessageRepository receivedMessages,
            IntegrationConnectionRepository connections,
            VerifyRoomMembership verifyRoomMembership) {
        return new StoreScreenedMessage(receivedMessages, connections, verifyRoomMembership);
    }

    /** 방 묶음을 언제 읽는지와 얼마나 들고 있는지. 값과 그 이유는 {@code integration.bundle}에 있다. */
    @Bean
    RoomBundleRules roomBundleRules(
            @Value("${integration.bundle.quiet}") Duration quiet,
            @Value("${integration.bundle.max-messages}") int maxMessages,
            @Value("${integration.bundle.max-age}") Duration maxAge,
            @Value("${integration.bundle.context-messages}") int contextMessages,
            @Value("${integration.bundle.context-retention}") Duration contextRetention,
            @Value("${integration.bundle.retention}") Duration retention,
            @Value("${integration.bundle.claim-lease}") Duration claimLease) {
        return new RoomBundleRules(
                quiet, maxMessages, maxAge, contextMessages, contextRetention, retention, claimLease);
    }

    /** 관문 바로 뒤에서 선별 워커가 부른다. 통과한 방 메시지는 통으로, 떨어진 것은 최근 말로만. */
    @Bean
    GatherRoomMessages gatherRoomMessages(RoomBundleBin roomBundleBin, RoomBundleRules roomBundleRules) {
        return new GatherRoomMessages(roomBundleBin, roomBundleRules, Clock.systemUTC());
    }

    /** 읽을 때가 된 묶음을 한 번만 집는다. 나눠 주는 쪽은 묶음 워커다. */
    @Bean
    ClaimRoomBundles claimRoomBundles(
            RoomBundleBin roomBundleBin,
            RoomBundleRules roomBundleRules,
            @Value("${integration.bundle.batch-size}") int batchSize) {
        return new ClaimRoomBundles(roomBundleBin, roomBundleRules, Clock.systemUTC(), batchSize);
    }

    /**
     * 받는 사람이 지금도 그 방에 있는지 확인한다. 제공자별 어댑터가 올라와 있는 제공자만 확인할 수 있고, 어댑터가
     * 없는 제공자의 받는 사람은 본문을 읽어 온 연동 말고는 빠진다(닫힌 쪽으로 실패한다).
     */
    @Bean
    VerifyRoomMembership verifyRoomMembership(
            ObjectProvider<RoomMembershipGateway> roomMembershipGateways,
            RoomMembershipMemory roomMembershipMemory,
            RefreshIntegrationConnection refreshIntegrationConnection) {
        return new VerifyRoomMembership(
                roomMembershipGateways.stream().toList(), roomMembershipMemory, refreshIntegrationConnection);
    }

    /**
     * 공휴일은 사용자별 데이터가 아니라 나라별 데이터다. 소유자 검사가 없고, 그래서 쓰기 유스케이스도
     * 없다 — 표를 채우는 것은 마이그레이션의 시드와 아래 동기화뿐이다.
     */
    @Bean
    ListHolidays listHolidays(
            HolidayRepository holidays, HolidayRuleRepository holidayRules, HolidayYearCoverageRepository coverage) {
        return new ListHolidays(holidays, holidayRules, coverage);
    }

    // ---- 근무표 ----

    /** 근무표 쪽이 모임에 묻는 창구 — 모임장 확인과 지금 멤버. 근무표 도메인은 모임 도메인을 모른다. */
    @Bean
    RosterTeams rosterTeams(Teams teams) {
        return new TeamSideRosterTeams(teams);
    }

    /** 필요 인원의 공휴일 인원을 고르는 공휴일 — 공휴일 모듈이 아는 날. */
    @Bean
    RosterHolidays rosterHolidays(ListHolidays listHolidays) {
        return new CalendarRosterHolidays(listHolidays);
    }

    @Bean
    RosterLimits rosterLimits(PlanProperties plans) {
        return plans.roster().toDomain();
    }

    @Bean
    ListRosterTemplates listRosterTemplates(RosterTemplates rosterTemplates, RosterTeams rosterTeams) {
        return new ListRosterTemplates(rosterTemplates, rosterTeams);
    }

    @Bean
    SaveRosterTemplate saveRosterTemplate(RosterTemplates rosterTemplates, RosterTeams rosterTeams) {
        return new SaveRosterTemplate(rosterTemplates, rosterTeams, Clock.systemUTC());
    }

    @Bean
    DeleteRosterTemplate deleteRosterTemplate(RosterTemplates rosterTemplates, RosterTeams rosterTeams) {
        return new DeleteRosterTemplate(rosterTemplates, rosterTeams, Clock.systemUTC());
    }

    @Bean
    RosterGate rosterGate(Rosters rosters, RosterTeams rosterTeams) {
        return new RosterGate(rosters, rosterTeams);
    }

    @Bean
    CreateRoster createRoster(
            Rosters rosters,
            RosterTemplates rosterTemplates,
            RosterTeams rosterTeams,
            RosterLimits rosterLimits,
            RosterNotesLimit rosterNotesLimit) {
        return new CreateRoster(
                rosters, rosterTemplates, rosterTeams, rosterLimits, rosterNotesLimit, Clock.systemUTC());
    }

    /** 근무표 메모 한도 — 근무 일정의 메모로 실리므로 일정 메모와 같은 규칙(모임장의 요금제). */
    @Bean
    RosterNotesLimit rosterNotesLimit(ResolveUserPlan plans) {
        PlanScheduleNotesLimit notes = new PlanScheduleNotesLimit(plans);
        return notes::maxNotesFor;
    }

    /** 받는 중에 신청 마감을 옮기면 근무할 멤버에게 "마감이 바뀌었어요" — 신청 받기 알림 갈래로 커밋 뒤에. */
    @Bean
    UpdateRoster updateRoster(
            Rosters rosters,
            RosterGate rosterGate,
            RosterNotesLimit rosterNotesLimit,
            RosterRequestEvents rosterRequestEvents) {
        return new UpdateRoster(rosters, rosterGate, rosterNotesLimit, rosterRequestEvents, Clock.systemUTC());
    }

    @Bean
    ViewRosters viewRosters(Rosters rosters, RosterTeams rosterTeams, RosterGate rosterGate) {
        return new ViewRosters(rosters, rosterTeams, rosterGate);
    }

    @Bean
    EditRosterMembers editRosterMembers(
            Rosters rosters,
            RosterGate rosterGate,
            RosterTemplates rosterTemplates,
            RosterLimits rosterLimits,
            RosterCalendar rosterCalendar,
            RosterEvents rosterEvents,
            CloseStaleRosterSwaps closeStaleRosterSwaps) {
        return new EditRosterMembers(
                rosters,
                rosterGate,
                rosterTemplates,
                rosterLimits,
                rosterCalendar,
                rosterEvents,
                closeStaleRosterSwaps,
                Clock.systemUTC());
    }

    @Bean
    ConvertRosterGuest convertRosterGuest(
            Rosters rosters,
            RosterGate rosterGate,
            RosterTemplates rosterTemplates,
            CheckRoster checkRoster,
            RosterSolveRuns rosterSolveRuns,
            RosterCalendar rosterCalendar,
            RosterEvents rosterEvents) {
        return new ConvertRosterGuest(
                rosters,
                rosterGate,
                rosterTemplates,
                checkRoster,
                rosterSolveRuns,
                rosterCalendar,
                rosterEvents,
                Clock.systemUTC());
    }

    @Bean
    SetRosterDayDemand setRosterDayDemand(Rosters rosters, RosterGate rosterGate, RosterLimits rosterLimits) {
        return new SetRosterDayDemand(rosters, rosterGate, rosterLimits, Clock.systemUTC());
    }

    @Bean
    StartRosterEditing startRosterEditing(Rosters rosters, RosterGate rosterGate, CheckRoster checkRoster) {
        return new StartRosterEditing(rosters, rosterGate, checkRoster, Clock.systemUTC());
    }

    /** 다듬기 경고·칸 후보·사전 점검 — 풀이기 없이 코드로 답한다({@code RosterRules}). */
    @Bean
    CheckRoster checkRoster(
            Rosters rosters, RosterGate rosterGate, RosterHolidays rosterHolidays, RosterRequests rosterRequests) {
        return new CheckRoster(rosters, rosterGate, rosterHolidays, rosterRequests);
    }

    @Bean
    AssignRosterShifts assignRosterShifts(
            Rosters rosters, RosterGate rosterGate, CheckRoster checkRoster, RosterLimits rosterLimits) {
        return new AssignRosterShifts(rosters, rosterGate, checkRoster, rosterLimits, Clock.systemUTC());
    }

    /** 말로 바꾸는 칸(Omni 근무 에이전트) — 게시된 근무표는 그 칸만 게시본에 바로, 게시 전이면 다듬기에(Q1). */
    @Bean
    EditRosterCells editRosterCells(
            Rosters rosters,
            RosterGate rosterGate,
            CheckRoster checkRoster,
            PublishRoster publishRoster,
            RosterLimits rosterLimits) {
        return new EditRosterCells(rosters, rosterGate, checkRoster, publishRoster, rosterLimits, Clock.systemUTC());
    }

    @Bean
    DeleteRoster deleteRoster(
            Rosters rosters,
            RosterGate rosterGate,
            RosterCalendar rosterCalendar,
            CloseStaleRosterSwaps closeStaleRosterSwaps) {
        return new DeleteRoster(rosters, rosterGate, rosterCalendar, closeStaleRosterSwaps, Clock.systemUTC());
    }

    /**
     * 근무표가 멤버 캘린더에 닿는 창구 — 배정 한 칸 = 그 멤버 한 사람만의 모임 일정(근무표 서버 설계 4절 A). 만들기는 모임 일정 만들기의 근무
     * 길을 탄다.
     */
    @Bean
    RosterCalendar rosterCalendar(
            CreateTeamSchedule createTeamSchedule,
            ScheduleRepository schedules,
            TeamScheduleRecords teamScheduleRecords,
            TeamDirectory teamDirectory,
            DropShiftOvertimes dropShiftOvertimes) {
        return new ScheduleSideRosterCalendar(
                createTeamSchedule, schedules, teamScheduleRecords, teamDirectory, dropShiftOvertimes);
    }

    /** 근무표 알림 — 게시·바뀜·빠짐. 커밋 뒤에, 한 사람에게 한 revision에 한 통. */
    @Bean
    RosterEvents rosterEvents(
            SendPushNotification sendPushNotification,
            TeamDirectory teamDirectory,
            ScheduleMembers scheduleMembers,
            AfterCommit afterCommit) {
        return new RosterPushes(sendPushNotification, teamDirectory, scheduleMembers, afterCommit);
    }

    /** 일정 응답의 근무 표시({@code team.shift}) — 근무 일정이 가리키는 근무표의 근무 시간대·포지션과 진행 중인 근무 바꾸기. */
    @Bean
    ScheduleShifts scheduleShifts(
            Rosters rosters,
            RosterSwaps rosterSwaps,
            TeamDirectory teamDirectory,
            ScheduleMembers scheduleMembers,
            RosterBlocks rosterBlocks) {
        return new RosterSideScheduleShifts(rosters, rosterSwaps, teamDirectory, scheduleMembers, rosterBlocks);
    }

    @Bean
    PublishRoster publishRoster(
            Rosters rosters,
            RosterGate rosterGate,
            CheckRoster checkRoster,
            RosterCalendar rosterCalendar,
            RosterEvents rosterEvents) {
        return new PublishRoster(rosters, rosterGate, checkRoster, rosterCalendar, rosterEvents, Clock.systemUTC());
    }

    @Bean
    ViewPublishedRoster viewPublishedRoster(RosterGate rosterGate, CheckRoster checkRoster) {
        return new ViewPublishedRoster(rosterGate, checkRoster, Clock.systemUTC());
    }

    @Bean
    ListRosterCards listRosterCards(
            Rosters rosters,
            RosterTeams rosterTeams,
            CheckRoster checkRoster,
            RosterRequests rosterRequests,
            RosterSolveRuns rosterSolveRuns,
            RosterSwaps rosterSwaps,
            ViewRosterSwaps viewRosterSwaps) {
        return new ListRosterCards(
                rosters,
                rosterTeams,
                checkRoster,
                rosterRequests,
                rosterSolveRuns,
                rosterSwaps,
                Clock.systemUTC(),
                viewRosterSwaps);
    }

    /** 근무 바꾸기가 보는 차단 관계 — 방향을 보지 않는다(일정 쪽과 같은 조회). */
    @Bean
    RosterBlocks rosterBlocks(BlockedPeople blockedPeople) {
        return blockedPeople::of;
    }

    /**
     * 근무 바꾸기 알림(대신할 사람 찾기의 초대·모두 어려워요·모임장에게 알리기 포함) — 커밋 뒤에, 요청·소식·받는 사람마다 한 통({@code
     * team:roster-swap:{swapId}:{event}:{user}}).
     */
    @Bean
    RosterSwapEvents rosterSwapEvents(
            SendPushNotification sendPushNotification,
            TeamDirectory teamDirectory,
            ScheduleMembers scheduleMembers,
            Rosters rosters,
            RosterBlocks rosterBlocks,
            AfterCommit afterCommit) {
        return new RosterSwapPushes(
                sendPushNotification, teamDirectory, scheduleMembers, rosters, rosterBlocks, afterCommit);
    }

    /** 마감 정기 작업 — 마감이 지난 열린 요청을 EXPIRED로({@code RosterRequestWorker}의 한 단계). */
    @Bean
    ExpireRosterSwaps expireRosterSwaps(Rosters rosters, RosterSwaps rosterSwaps, RosterSwapEvents rosterSwapEvents) {
        return new ExpireRosterSwaps(rosters, rosterSwaps, rosterSwapEvents, Clock.systemUTC());
    }

    @Bean
    CloseStaleRosterSwaps closeStaleRosterSwaps(RosterSwaps rosterSwaps, RosterSwapEvents rosterSwapEvents) {
        return new CloseStaleRosterSwaps(rosterSwaps, rosterSwapEvents);
    }

    @Bean
    RequestRosterSwap requestRosterSwap(
            Rosters rosters,
            RosterGate rosterGate,
            CheckRoster checkRoster,
            RosterSwaps rosterSwaps,
            RosterBlocks rosterBlocks,
            RosterSwapEvents rosterSwapEvents) {
        return new RequestRosterSwap(
                rosters, rosterGate, checkRoster, rosterSwaps, rosterBlocks, rosterSwapEvents, Clock.systemUTC());
    }

    @Bean
    AnswerRosterSwap answerRosterSwap(
            Rosters rosters,
            RosterGate rosterGate,
            RosterTeams rosterTeams,
            CheckRoster checkRoster,
            RosterSwaps rosterSwaps,
            RosterBlocks rosterBlocks,
            PublishRoster publishRoster,
            RosterSwapEvents rosterSwapEvents) {
        return new AnswerRosterSwap(
                rosters,
                rosterGate,
                rosterTeams,
                checkRoster,
                rosterSwaps,
                rosterBlocks,
                publishRoster,
                rosterSwapEvents,
                Clock.systemUTC());
    }

    @Bean
    ViewRosterSwaps viewRosterSwaps(
            Rosters rosters,
            RosterGate rosterGate,
            RosterTeams rosterTeams,
            CheckRoster checkRoster,
            RosterSwaps rosterSwaps,
            RosterBlocks rosterBlocks) {
        return new ViewRosterSwaps(rosters, rosterGate, rosterTeams, checkRoster, rosterSwaps, rosterBlocks);
    }

    /** 신청 받기 알림 — 열기·마감 하루 전·다시 알리기·마감 바뀜·물어보기. 커밋 뒤에, 같은 알림은 한 번. */
    @Bean
    RosterRequestEvents rosterRequestEvents(
            SendPushNotification sendPushNotification,
            TeamDirectory teamDirectory,
            ScheduleMembers scheduleMembers,
            AfterCommit afterCommit) {
        return new RosterRequestPushes(sendPushNotification, teamDirectory, scheduleMembers, afterCommit);
    }

    @Bean
    RosterRequestWindow rosterRequestWindow(
            Rosters rosters,
            RosterGate rosterGate,
            RosterTeams rosterTeams,
            CheckRoster checkRoster,
            RosterRequests rosterRequests,
            RosterRequestEvents rosterRequestEvents,
            QueueRosterSolve queueRosterSolve) {
        return new RosterRequestWindow(
                rosters,
                rosterGate,
                rosterTeams,
                checkRoster,
                rosterRequests,
                rosterRequestEvents,
                queueRosterSolve,
                Clock.systemUTC());
    }

    // ---- 근무표 계산(풀이기, 설계 5절) ----

    @Bean
    RosterSolveSettings rosterSolveSettings(RosterProperties roster) {
        return roster.toSolveSettings();
    }

    /** 계산이 끝났다는 알림 — 모임장에게, 계산 하나에 한 통. 커밋 뒤에. */
    @Bean
    RosterSolveEvents rosterSolveEvents(
            SendPushNotification sendPushNotification, TeamDirectory teamDirectory, AfterCommit afterCommit) {
        return new RosterSolvePushes(sendPushNotification, teamDirectory, afterCommit);
    }

    /** 계산을 싣는 자리 — 근무표 트랜잭션 안의 아웃박스 줄 + 커밋 뒤 대기열. */
    @Bean
    QueueRosterSolve queueRosterSolve(
            RosterSolveRuns rosterSolveRuns,
            RosterSolveQueue rosterSolveQueue,
            RosterSolveEvents rosterSolveEvents,
            CheckRoster checkRoster,
            AfterCommit afterCommit,
            RosterSolveSettings rosterSolveSettings) {
        return new QueueRosterSolve(
                rosterSolveRuns, rosterSolveQueue, rosterSolveEvents, checkRoster, afterCommit, rosterSolveSettings);
    }

    @Bean
    StartRosterSolve startRosterSolve(
            Rosters rosters,
            RosterGate rosterGate,
            CheckRoster checkRoster,
            RosterSolveRuns rosterSolveRuns,
            QueueRosterSolve queueRosterSolve,
            RosterSolveSettings rosterSolveSettings) {
        return new StartRosterSolve(
                rosters,
                rosterGate,
                checkRoster,
                rosterSolveRuns,
                queueRosterSolve,
                rosterSolveSettings,
                Clock.systemUTC());
    }

    @Bean
    RunRosterSolve runRosterSolve(
            Rosters rosters,
            RosterSolveRuns rosterSolveRuns,
            RosterSolver rosterSolver,
            CheckRoster checkRoster,
            RosterSolveEvents rosterSolveEvents,
            RosterSolveSettings rosterSolveSettings) {
        return new RunRosterSolve(
                rosters,
                rosterSolveRuns,
                rosterSolver,
                checkRoster,
                rosterSolveEvents,
                rosterSolveSettings,
                Clock.systemUTC());
    }

    @Bean
    SweepRosterSolveRuns sweepRosterSolveRuns(
            RosterSolveRuns rosterSolveRuns,
            RosterSolveQueue rosterSolveQueue,
            RosterSolveSettings rosterSolveSettings) {
        return new SweepRosterSolveRuns(rosterSolveRuns, rosterSolveQueue, rosterSolveSettings, Clock.systemUTC());
    }

    @Bean
    ViewRosterSolve viewRosterSolve(
            Rosters rosters, RosterGate rosterGate, RosterSolveRuns rosterSolveRuns, CheckRoster checkRoster) {
        return new ViewRosterSolve(rosters, rosterGate, rosterSolveRuns, checkRoster);
    }

    @Bean
    ChooseRosterCandidate chooseRosterCandidate(
            Rosters rosters, RosterGate rosterGate, RosterSolveRuns rosterSolveRuns, CheckRoster checkRoster) {
        return new ChooseRosterCandidate(rosters, rosterGate, rosterSolveRuns, checkRoster, Clock.systemUTC());
    }

    @Bean
    AdvanceRosterRequests advanceRosterRequests(Rosters rosters, RosterRequestWindow rosterRequestWindow) {
        return new AdvanceRosterRequests(rosters, rosterRequestWindow, Clock.systemUTC());
    }

    @Bean
    SubmitRosterRequest submitRosterRequest(Rosters rosters, RosterTeams rosterTeams, RosterRequests rosterRequests) {
        return new SubmitRosterRequest(rosters, rosterTeams, rosterRequests, Clock.systemUTC());
    }

    @Bean
    ViewRosterRequests viewRosterRequests(Rosters rosters, RosterGate rosterGate, RosterRequests rosterRequests) {
        return new ViewRosterRequests(rosters, rosterGate, rosterRequests, Clock.systemUTC());
    }

    @Bean
    AskRosterMember askRosterMember(
            Rosters rosters,
            RosterGate rosterGate,
            RosterTeams rosterTeams,
            RosterAsks rosterAsks,
            RosterRequests rosterRequests,
            RosterRequestEvents rosterRequestEvents,
            QueueRosterSolve queueRosterSolve) {
        return new AskRosterMember(
                rosters,
                rosterGate,
                rosterTeams,
                rosterAsks,
                rosterRequests,
                rosterRequestEvents,
                queueRosterSolve,
                Clock.systemUTC());
    }

    /** 출처가 꺼져 있으면 무동작 구현이 올라온다. 그때 앱이 받는 것은 규칙표가 아는 양력 고정까지다. */
    @Bean
    SyncHolidays syncHolidays(
            HolidayCalendarSource holidayCalendarSource,
            HolidayRepository holidays,
            HolidayYearCoverageRepository coverage) {
        return new SyncHolidays(holidayCalendarSource, holidays, coverage, Clock.systemUTC());
    }

    /** 어느 해를 물을지 정하는 정책. 한 해를 어떻게 반영할지는 {@link SyncHolidays}가 안다. */
    @Bean
    BackfillHolidays backfillHolidays(SyncHolidays syncHolidays, HolidayYearCoverageRepository coverage) {
        return new BackfillHolidays(syncHolidays, coverage, Clock.systemUTC());
    }

    /**
     * 관리 콘솔의 신원. 사용자 유스케이스와 같은 자리에서 조립하지만 저장소도 토큰도 갈려 있다 —
     * {@code domain:admin}은 {@code domain:user}를 참조하지 않는다.
     */
    @Bean
    RecordAdminAction recordAdminAction(AdminAuditLogRepository adminAuditLogs) {
        return new RecordAdminAction(adminAuditLogs, Clock.systemUTC());
    }

    @Bean
    SignInAdmin signInAdmin(
            AdminRepository admins,
            AdminPasswordHasher adminPasswords,
            AdminTokenIssuer adminTokens,
            RecordAdminAction recordAdminAction) {
        return new SignInAdmin(admins, adminPasswords, adminTokens, recordAdminAction, Clock.systemUTC());
    }

    /**
     * 개인정보를 여는 경로가 요청마다 계정을 다시 읽는 자리. 토큰의 등급을 그대로 믿으면 정지·강등이
     * 토큰 수명(8시간)만큼 늦게 먹힌다.
     */
    @Bean
    AuthorizeAdminAccess authorizeAdminAccess(AdminRepository admins) {
        return new AuthorizeAdminAccess(admins);
    }

    @Bean
    ListAdminUsers listAdminUsers(AdminUserDirectoryRepository adminUsers) {
        return new ListAdminUsers(adminUsers);
    }

    /** 상세 조회는 감사 로그를 남긴다. 그래서 목록과 달리 기록기를 함께 받는다. */
    @Bean
    GetAdminUser getAdminUser(AdminUserDirectoryRepository adminUsers, RecordAdminAction recordAdminAction) {
        return new GetAdminUser(adminUsers, recordAdminAction);
    }

    @Bean
    com.jaeychoi.omnime.domain.interpretation.job.GetInterpretationUsage getInterpretationUsage(
            InterpretationQuota interpretationQuota,
            com.jaeychoi.omnime.domain.interpretation.job.QuotaResetRepository quotaResets) {
        return new com.jaeychoi.omnime.domain.interpretation.job.GetInterpretationUsage(
                interpretationQuota, quotaResets);
    }

    /** {@code domain:admin}은 한도를 알지 못한다. 초기화를 실제로 남기는 일은 여기서 한도 쪽 저장소에 엮는다. */
    @Bean
    com.jaeychoi.omnime.domain.admin.directory.UserUsageResets userUsageResets(
            com.jaeychoi.omnime.domain.interpretation.job.QuotaResetRepository quotaResets) {
        return quotaResets::record;
    }

    @Bean
    com.jaeychoi.omnime.domain.admin.directory.ResetUserUsage resetUserUsage(
            com.jaeychoi.omnime.domain.admin.directory.UserUsageResets userUsageResets,
            RecordAdminAction recordAdminAction) {
        return new com.jaeychoi.omnime.domain.admin.directory.ResetUserUsage(
                userUsageResets, recordAdminAction, Clock.systemUTC());
    }

    @Bean
    ListAdminInquiries listAdminInquiries(AdminInquiryRepository adminInquiries) {
        return new ListAdminInquiries(adminInquiries);
    }

    /** 상세 조회는 감사 로그를 남긴다. 목록에 본문이 실리지 않는 것과 한 쌍이다. */
    @Bean
    GetAdminInquiry getAdminInquiry(AdminInquiryRepository adminInquiries, RecordAdminAction recordAdminAction) {
        return new GetAdminInquiry(adminInquiries, recordAdminAction);
    }

    /**
     * 콘솔이 문의를 고치는 유일한 경로라 기록기를 함께 받는다. 시각의 출처도 여기서 정해진다. 답 쓰기·감사 로그가 한 트랜잭션이고(유스케이스의
     * {@code @Transactional}) 문의한 사람에게 알림은 커밋 뒤 한 번이다.
     */
    @Bean
    AnswerInquiry answerInquiry(
            AdminInquiryRepository adminInquiries,
            RecordAdminAction recordAdminAction,
            InquiryAnswerNotices inquiryAnswerNotices) {
        return new AnswerInquiry(adminInquiries, recordAdminAction, inquiryAnswerNotices, Clock.systemUTC());
    }

    /** 문의한 사람에게 "문의에 답변이 왔어요" — 커밋 뒤, 문의 하나에 한 번. */
    @Bean
    InquiryAnswerNotices inquiryAnswerNotices(
            SendPushNotification sendPushNotification,
            AfterCommit afterCommit,
            SupportAwareNotices supportAwareNotices) {
        return supportAwareNotices.around(new InquiryAnsweredPushes(sendPushNotification, afterCommit));
    }

    /**
     * 콘솔의 공지 목록·상세는 감사 로그를 남기지 않는다. 공지는 원래 모두에게 공개되는 글이고
     * 목록에 본문도 없어, 읽은 것을 기록해서 지킬 것이 없다 — 문의와 갈리는 지점이 이것이다.
     */
    @Bean
    ListAdminNotices listAdminNotices(AdminNoticeRepository adminNotices) {
        return new ListAdminNotices(adminNotices);
    }

    @Bean
    GetAdminNotice getAdminNotice(AdminNoticeRepository adminNotices) {
        return new GetAdminNotice(adminNotices);
    }

    /** 쓰기 셋은 전부 기록을 남긴다. 사용자 전체에게 나가는 글이라 누가 언제 손댔는지가 남아야 한다. */
    @Bean
    WriteNotice writeNotice(
            AdminNoticeRepository adminNotices,
            RecordAdminAction recordAdminAction,
            AttachNoticeImages attachNoticeImages) {
        return new WriteNotice(adminNotices, recordAdminAction, attachNoticeImages);
    }

    @Bean
    EditNotice editNotice(
            AdminNoticeRepository adminNotices,
            RecordAdminAction recordAdminAction,
            AttachNoticeImages attachNoticeImages) {
        return new EditNotice(adminNotices, recordAdminAction, attachNoticeImages);
    }

    /** 공지 사진은 프로필 사진과 같은 공개 버킷에 놓인다. 올리기 주소의 수명도 같다. */
    @Bean
    NoticeImageStorage noticeImageStorage(
            AssetStorage assetStorage, @Value("${storage.upload-url-ttl}") Duration uploadUrlTtl) {
        return new AssetBackedNoticeImageStorage(assetStorage, uploadUrlTtl);
    }

    @Bean
    RequestNoticeImageUpload requestNoticeImageUpload(NoticeImageRepository noticeImages, NoticeImageStorage storage) {
        return new RequestNoticeImageUpload(noticeImages, storage);
    }

    @Bean
    CompleteNoticeImageUpload completeNoticeImageUpload(NoticeImageRepository noticeImages) {
        return new CompleteNoticeImageUpload(noticeImages);
    }

    @Bean
    AttachNoticeImages attachNoticeImages(
            NoticeImageRepository noticeImages, NoticeImageReferences references, NoticeImageStorage storage) {
        return new AttachNoticeImages(noticeImages, references, storage);
    }

    @Bean
    CleanUpNoticeImages cleanUpNoticeImages(
            NoticeImageRepository noticeImages,
            NoticeImageStorage storage,
            @Value("${admin.notice-images.retention}") Duration retention) {
        return new CleanUpNoticeImages(noticeImages, storage, retention, Clock.systemUTC());
    }

    /** 되돌릴 수 없으므로 기록이 특히 중요하다. 지워진 뒤에는 그 글이 있었다는 사실을 로그만이 말한다. */
    @Bean
    DeleteNotice deleteNotice(AdminNoticeRepository adminNotices, RecordAdminAction recordAdminAction) {
        return new DeleteNotice(adminNotices, recordAdminAction);
    }

    /**
     * 광고성 푸시의 받는 사람. 동의 판정은 발송 경로의 {@link PushRecipientPolicy}({@code MARKETING} 갈래)를 그대로
     * 묻는다 — 화면이 세는 수와 실제로 나가는 곳이 같은 규칙 하나를 쓴다. 시각은 {@link Clock} 빈에서 온다. 야간
     * 잠금이 시각에 매여 있어 시험이 시계를 바꿔 끼울 수 있어야 한다.
     */
    @Bean
    FindMarketingRecipients findMarketingRecipients(
            MarketingAudienceRepository marketingAudience, PushRecipientPolicy pushRecipients) {
        return new FindMarketingRecipients(
                marketingAudience, new PolicyMarketingConsent(pushRecipients), QuietHours.STANDARD);
    }

    @Bean
    GetMarketingAudience getMarketingAudience(FindMarketingRecipients findMarketingRecipients, Clock clock) {
        return new GetMarketingAudience(findMarketingRecipients, QuietHours.STANDARD, clock);
    }

    /** 접수만 한다. 사용자에게 광고가 나가는 경로라 감사 기록을 남긴다. */
    @Bean
    RequestMarketingPush requestMarketingPush(
            MarketingCampaignRepository marketingCampaigns,
            FindMarketingRecipients findMarketingRecipients,
            RecordAdminAction recordAdminAction,
            Clock clock) {
        return new RequestMarketingPush(
                marketingCampaigns, findMarketingRecipients, QuietHours.STANDARD, recordAdminAction, clock);
    }

    /** 앱이 알린 열람. 받는 사람이고 닿았을 때 한 번만 센다 — 판정은 저장소의 조건부 UPDATE다. */
    @Bean
    RecordMarketingPushOpen recordMarketingPushOpen(MarketingCampaignRepository marketingCampaigns, Clock clock) {
        return new RecordMarketingPushOpen(marketingCampaigns, clock);
    }

    @Bean
    ListMarketingCampaigns listMarketingCampaigns(MarketingCampaignRepository marketingCampaigns) {
        return new ListMarketingCampaigns(marketingCampaigns);
    }

    /**
     * 실제 발송. 기존 발송 입구를 {@code MARKETING} 갈래로 지나므로 수신 동의·기기·중복 방지가 다른 알림과 같다. 워커가
     * 꺼진 프로세스에도 빈은 있다 — 워커만 이것을 부른다.
     */
    @Bean
    DeliverMarketingPushes deliverMarketingPushes(
            MarketingCampaignRepository marketingCampaigns,
            SendPushNotification sendPushNotification,
            Clock clock,
            @Value("${admin.marketing-push.batch-size}") int batchSize,
            @Value("${admin.marketing-push.claim-timeout}") Duration claimTimeout) {
        return new DeliverMarketingPushes(
                marketingCampaigns,
                new NotificationMarketingPushSender(sendPushNotification),
                QuietHours.STANDARD,
                clock,
                batchSize,
                claimTimeout);
    }

    @Bean
    BootstrapAdmin bootstrapAdmin(AdminRepository admins, AdminPasswordHasher adminPasswords) {
        return new BootstrapAdmin(admins, adminPasswords, Clock.systemUTC());
    }

    // 관리자 계정 화면(OWNER만) — 만들기·역할·정지는 잠금 하나로 줄 서고, 바꾼 것과 감사 로그 MANAGE_ADMIN이 한 트랜잭션이다.
    @Bean
    ListAdminAccounts listAdminAccounts(AdminAccounts adminAccounts) {
        return new ListAdminAccounts(adminAccounts);
    }

    @Bean
    CreateAdminAccount createAdminAccount(
            AdminAccounts adminAccounts, AdminPasswordHasher adminPasswords, RecordAdminAction recordAdminAction) {
        return new CreateAdminAccount(adminAccounts, adminPasswords, recordAdminAction, Clock.systemUTC());
    }

    @Bean
    ChangeAdminRole changeAdminRole(AdminAccounts adminAccounts, RecordAdminAction recordAdminAction) {
        return new ChangeAdminRole(adminAccounts, recordAdminAction, Clock.systemUTC());
    }

    @Bean
    ChangeAdminStatus changeAdminStatus(AdminAccounts adminAccounts, RecordAdminAction recordAdminAction) {
        return new ChangeAdminStatus(adminAccounts, recordAdminAction, Clock.systemUTC());
    }

    /**
     * 운영 지표는 여러 도메인의 이력을 가로질러 읽는다. 도메인 모듈끼리 의존하지 않으므로 질의를
     * {@code domain:admin}의 포트로 선언하고 {@code infrastructure:persistence}가 SQL로 구현한다 —
     * 집계를 도메인 모델 위에서 조립하면 행을 전부 끌어와 애플리케이션에서 세게 된다.
     */
    @Bean
    GetInterpretationQuality getInterpretationQuality(InterpretationQualityRepository qualityMetrics) {
        return new GetInterpretationQuality(qualityMetrics);
    }

    @Bean
    GetScreeningMetrics getScreeningMetrics(ScreeningMetricsRepository screeningMetrics) {
        return new GetScreeningMetrics(screeningMetrics);
    }

    @Bean
    GetUsage getUsage(UsageMetricsRepository usageMetrics) {
        return new GetUsage(usageMetrics);
    }

    @Bean
    GetRetention getRetention(UsageMetricsRepository usageMetrics, Clock clock) {
        return new GetRetention(usageMetrics, clock);
    }

    /**
     * 비용 화면의 설정 값. 환율은 예산 계산({@link #interpretationQuota})과 같은 값을 쓴다 — 둘이 다르면 "예산 선에 닿은 사람"이
     * 실제 예산과 어긋난다.
     */
    @Bean
    CostAssumptions costAssumptions(
            @Value("${ai.budget.krw-per-usd}") BigDecimal krwPerUsd,
            @Value("${admin.metrics.assumed-monthly-revenue-krw}") long assumedMonthlyRevenueKrw,
            @Value("${admin.metrics.ai-cost-share-limit}") double aiCostShareLimit) {
        return new CostAssumptions(krwPerUsd, assumedMonthlyRevenueKrw, aiCostShareLimit);
    }

    /** {@code domain:admin}은 요금제를 모른다. 사람마다의 예산은 결제 도메인과 요금제 설정을 여기서 엮어 넘긴다. */
    @Bean
    AiBudgets aiBudgets(ResolveUserPlan plans, PlanProperties planProperties) {
        return new AiBudgets() {
            @Override
            public long monthlyBudgetKrw(UUID userId) {
                return planProperties.monthlyAiBudgetKrw(plans.of(userId).plan());
            }

            @Override
            public long lowestMonthlyBudgetKrw() {
                return Arrays.stream(PlanId.values())
                        .mapToLong(planProperties::monthlyAiBudgetKrw)
                        .min()
                        .orElse(0);
            }
        };
    }

    @Bean
    GetHome getHome(
            HomeMetricsRepository homeMetrics,
            RegistrationMetricsRepository registrationMetrics,
            AiCostRepository aiCosts,
            CostAssumptions costAssumptions,
            Clock clock) {
        return new GetHome(homeMetrics, registrationMetrics, aiCosts, costAssumptions, clock);
    }

    /** 운영 상태판의 프로세스 지표 — 이 프로세스의 Micrometer 레지스트리만 읽는다(관리 콘솔 개편 Q2 ①). */
    @Bean
    OpsProcessReadings opsProcessReadings(io.micrometer.core.instrument.MeterRegistry registry) {
        return new MicrometerOpsProcessReadings(registry);
    }

    /**
     * 운영 상태판 수집(관리 콘솔 개편 5-1). 멈춘 해석 잡 기준은 한눈에의 "멈춘 작업"과 같은 10분, 오래 가져간 푸시 기준은 다시 가져가는 기준과 같다.
     */
    @Bean
    CollectOpsSnapshot collectOpsSnapshot(
            OpsRedisReadings redisReadings,
            OpsQueueReadings queueReadings,
            OpsProcessReadings processReadings,
            OpsSnapshotStore store,
            OpsSnapshotHistory history,
            Clock clock,
            @Value("${admin.ops-snapshot.retention}") Duration retention,
            @Value("${admin.ops-snapshot.interpretation-stuck-after}") Duration stuckAfter,
            @Value("${admin.marketing-push.claim-timeout}") Duration claimTimeout) {
        return new CollectOpsSnapshot(
                redisReadings,
                queueReadings,
                processReadings,
                store,
                history,
                clock,
                retention,
                stuckAfter,
                claimTimeout);
    }

    @Bean
    GetOpsSnapshot getOpsSnapshot(
            OpsSnapshotStore store, Clock clock, @Value("${admin.ops-snapshot.read-reuse}") Duration reuse) {
        return new GetOpsSnapshot(store, clock, reuse);
    }

    @Bean
    GetOpsTrend getOpsTrend(
            OpsSnapshotHistory history, Clock clock, @Value("${admin.ops-snapshot.trend-reuse}") Duration reuse) {
        return new GetOpsTrend(history, clock, reuse);
    }

    /** 운영 상태판에서 줄을 누르면 보는 큐 목록(VIEWER 이상). "멈춘 것"·"오래 쥔 것"의 기준은 수집기와 같은 설정이다. */
    @Bean
    ListOpsQueues listOpsQueues(
            OpsQueueRepository opsQueueRepository,
            Clock clock,
            @Value("${admin.ops-snapshot.interpretation-stuck-after}") Duration stuckAfter,
            @Value("${admin.marketing-push.claim-timeout}") Duration claimTimeout) {
        return new ListOpsQueues(opsQueueRepository, clock, stuckAfter, claimTimeout);
    }

    /** 처리함 — 문의·신고 운영 건 목록, 커서 넘김(VIEWER 이상). */
    @Bean
    ListInbox listInbox(InboxRepository inboxRepository, Clock clock) {
        return new ListInbox(inboxRepository, clock);
    }

    @Bean
    GetAiRegistrations getAiRegistrations(RegistrationMetricsRepository registrationMetrics) {
        return new GetAiRegistrations(registrationMetrics);
    }

    /** 여는 것은 이벤트라 퍼널과 같은 포트로 센다. 같은 이벤트가 두 화면에서 다른 숫자로 보이지 않게 한다. */
    @Bean
    GetManualRegistrations getManualRegistrations(
            FunnelRepository funnel, RegistrationMetricsRepository registrationMetrics) {
        return new GetManualRegistrations(funnel, registrationMetrics);
    }

    @Bean
    GetDeletedSchedules getDeletedSchedules(DeletedSchedulesRepository deletedSchedules) {
        return new GetDeletedSchedules(deletedSchedules);
    }

    @Bean
    GetActivation getActivation(ActivationRepository activations, Clock clock) {
        return new GetActivation(activations, clock);
    }

    @Bean
    GetAiCost getAiCost(AiCostRepository aiCosts, AiBudgets aiBudgets, CostAssumptions costAssumptions) {
        return new GetAiCost(aiCosts, aiBudgets, costAssumptions);
    }

    @Bean
    GetFeatureUsage getFeatureUsage(FunnelRepository funnel, FeatureUsageRepository featureUsage) {
        return new GetFeatureUsage(funnel, featureUsage);
    }

    @Bean
    GetBehaviorFeatures getBehaviorFeatures(
            FunnelRepository funnel, FeatureUsageRepository featureUsage, BehaviorEventRepository behaviorEvents) {
        return new GetBehaviorFeatures(funnel, featureUsage, behaviorEvents);
    }

    @Bean
    GetBehaviorFeature getBehaviorFeature(
            FunnelRepository funnel, FeatureUsageRepository featureUsage, FeatureTrendRepository featureTrend) {
        return new GetBehaviorFeature(funnel, featureUsage, featureTrend);
    }

    /** 앱 이벤트 카탈로그(analytics/catalog.yml). 틀린 목록은 여기서 서버 기동을 깬다. */
    @Bean
    EventCatalog eventCatalog() {
        return EventCatalog.bundled();
    }

    @Bean
    GetEventCatalog getEventCatalog(EventCatalog catalog) {
        return new GetEventCatalog(catalog);
    }

    @Bean
    ExploreEvent exploreEvent(EventCatalog catalog, FunnelRepository funnel, FeatureTrendRepository featureTrend) {
        return new ExploreEvent(catalog, funnel, featureTrend);
    }

    @Bean
    GetUnclassifiedEvents getUnclassifiedEvents(EventCatalog catalog, UnclassifiedEventRepository unclassified) {
        return new GetUnclassifiedEvents(catalog, unclassified);
    }

    @Bean
    GetScreenTime getScreenTime(ScreenTimeRepository screenTime, BehaviorEventRepository behaviorEvents) {
        return new GetScreenTime(screenTime, behaviorEvents);
    }

    @Bean
    GetBehaviorSettings getBehaviorSettings(
            SettingsBehaviorRepository settingsBehavior, BehaviorEventRepository behaviorEvents) {
        return new GetBehaviorSettings(settingsBehavior, behaviorEvents);
    }

    @Bean
    GetOnboardingFunnel getOnboardingFunnel(BehaviorEventRepository behaviorEvents) {
        return new GetOnboardingFunnel(behaviorEvents);
    }

    /** 열고 보내기는 퍼널과 같은 포트로 센다. 같은 이벤트가 두 화면에서 다른 숫자로 보이지 않게 한다. */
    @Bean
    GetAiSendFunnel getAiSendFunnel(FunnelRepository funnel, BehaviorEventRepository behaviorEvents) {
        return new GetAiSendFunnel(funnel, behaviorEvents);
    }

    @Bean
    GetUserActivity getUserActivity(ActivityTimelineRepository activityTimeline) {
        return new GetUserActivity(activityTimeline);
    }

    /** 사유 목록은 {@code domain:user}의 것이다. {@code domain:admin}은 그것을 모르므로 여기서 이름만 넘긴다. */
    @Bean
    com.jaeychoi.omnime.domain.admin.withdrawal.ListWithdrawalFeedback listWithdrawalFeedback(
            com.jaeychoi.omnime.domain.admin.withdrawal.AdminWithdrawalFeedbackRepository feedbacks) {
        return new com.jaeychoi.omnime.domain.admin.withdrawal.ListWithdrawalFeedback(
                feedbacks,
                java.util.Arrays.stream(com.jaeychoi.omnime.domain.user.withdrawal.WithdrawalReason.values())
                        .map(Enum::name)
                        .toList());
    }

    /** 상세는 감사 로그를 남긴다. 그래서 목록과 달리 기록기를 함께 받는다. */
    @Bean
    com.jaeychoi.omnime.domain.admin.withdrawal.GetWithdrawalFeedback getWithdrawalFeedback(
            com.jaeychoi.omnime.domain.admin.withdrawal.AdminWithdrawalFeedbackRepository feedbacks,
            RecordAdminAction recordAdminAction) {
        return new com.jaeychoi.omnime.domain.admin.withdrawal.GetWithdrawalFeedback(feedbacks, recordAdminAction);
    }

    /** 컨트롤러가 기간 기본값을 만들 때 쓴다. 시각의 출처를 한 곳으로 모은다. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    // ---- 신고·차단·금칙어·정지(소셜 네트워크 심사 대비, 2026-10-08) ----

    /**
     * 다른 사람에게 보이는 글의 금칙어 검사. 낱말은 표({@code banned_words})에 있고 {@code moderation.banned-words.refresh}마다 다시
     * 읽는다. 운영 콘솔이 고치면 이 서버는 곧바로 버린다({@link ModerationBannedWordCatalog}).
     */
    /**
     * 켜진 AI 지시문 판. 실린 판은 처음 물을 때(워커가 뜰 때 미리, {@link PromptRegistrationRunner}) DB에 올라가고, 운영 콘솔에서 켠 판은
     * 그 서버는 곧바로, 다른 서버는 {@code refresh} 안에 따라온다.
     */
    @Bean
    PromptRegistry promptRegistry(
            PromptVersions promptVersions, @Value("${interpretation.prompts.refresh}") Duration refresh) {
        return new PromptRegistry(promptVersions, PromptCatalog.bundled(), refresh, Clock.systemUTC());
    }

    @Bean
    ActivatePromptVersion activatePromptVersion(PromptVersions promptVersions, PromptRegistry promptRegistry) {
        return new ActivatePromptVersion(promptVersions, promptRegistry, Clock.systemUTC());
    }

    @Bean
    AiPromptCatalog aiPromptCatalog(
            PromptVersions promptVersions, PromptRegistry promptRegistry, ActivatePromptVersion activatePromptVersion) {
        return new InterpretationAiPromptCatalog(promptVersions, promptRegistry, activatePromptVersion);
    }

    @Bean
    ListAiPrompts listAiPrompts(AiPromptCatalog aiPromptCatalog) {
        return new ListAiPrompts(aiPromptCatalog);
    }

    @Bean
    ActivateAiPrompt activateAiPrompt(AiPromptCatalog aiPromptCatalog, RecordAdminAction recordAdminAction) {
        return new ActivateAiPrompt(aiPromptCatalog, recordAdminAction);
    }

    @Bean
    ContentFilter contentFilter(
            BannedWords bannedWords, @Value("${moderation.banned-words.refresh}") Duration refresh) {
        return new ContentFilter(bannedWords, refresh, Clock.systemUTC());
    }

    @Bean
    BannedWordCatalog bannedWordCatalog(BannedWords bannedWords, ContentFilter contentFilter) {
        return new ModerationBannedWordCatalog(bannedWords, contentFilter, Clock.systemUTC());
    }

    @Bean
    ListBannedWords listBannedWords(BannedWordCatalog bannedWordCatalog) {
        return new ListBannedWords(bannedWordCatalog);
    }

    @Bean
    AddBannedWords addBannedWords(BannedWordCatalog bannedWordCatalog, RecordAdminAction recordAdminAction) {
        return new AddBannedWords(bannedWordCatalog, recordAdminAction);
    }

    @Bean
    RemoveBannedWord removeBannedWord(BannedWordCatalog bannedWordCatalog, RecordAdminAction recordAdminAction) {
        return new RemoveBannedWord(bannedWordCatalog, recordAdminAction);
    }

    @Bean
    SuspendUser suspendUser(AdminUserSuspensions adminUserSuspensions, RecordAdminAction recordAdminAction) {
        return new SuspendUser(adminUserSuspensions, recordAdminAction, Clock.systemUTC());
    }

    /** 차단할 때 모임 쪽 정리 — 내보내기·나가기(알림 없음)와 둘 사이의 기다리는 가입 신청 지우기. */
    @Bean
    BlockedPairTeams blockedPairTeams(Teams teams, TeamSchedules teamSchedules) {
        return new BlockedPairTeams(teams, teamSchedules, Clock.systemUTC());
    }

    /** 차단할 때 일정 쪽 정리 — 함께하는 확정 일정 찾기·참석 취소·빼기, 기다리는 요청·조율 응답 빼기. */
    @Bean
    SeparateBlockedPair separateBlockedPair(
            BlockPairQueries blockPairQueries,
            ScheduleRepository schedules,
            ScheduleOccurrenceOverrides occurrenceOverrides,
            TeamScheduleRecords teamScheduleRecords,
            DeleteOrLeaveSchedule deleteOrLeaveSchedule,
            ShareLinks shareLinks,
            TogetherChallenges together,
            TimePolls timePolls) {
        return new SeparateBlockedPair(
                blockPairQueries,
                schedules,
                occurrenceOverrides,
                teamScheduleRecords,
                deleteOrLeaveSchedule,
                shareLinks,
                together::settleOpen,
                timePolls,
                Clock.systemUTC());
    }

    @Bean
    BlockSides blockSides(
            BlockedPairTeams blockedPairTeams, SeparateBlockedPair separateBlockedPair, TeamDirectory teamDirectory) {
        return new ModerationBlockSides(blockedPairTeams, separateBlockedPair, teamDirectory);
    }

    /** 차단할 사람이 있는가 — 탈퇴 판정은 {@code UserRepository#findById} 하나다. */
    @Bean
    BlockPeople blockPeople(UserRepository users) {
        return userId -> users.findById(userId).isPresent();
    }

    @Bean
    PreviewBlock previewBlock(BlockSides blockSides, BlockPeople blockPeople) {
        return new PreviewBlock(blockSides, blockPeople);
    }

    /** 차단하기 — 차단 줄·고른 정리·조용한 정리가 한 트랜잭션이다(유스케이스의 {@code @Transactional}). */
    @Bean
    BlockUser blockUser(UserBlocks userBlocks, BlockSides blockSides, BlockPeople blockPeople) {
        return new BlockUser(userBlocks, blockSides, blockPeople, Clock.systemUTC());
    }

    @Bean
    UnblockUser unblockUser(UserBlocks userBlocks) {
        return new UnblockUser(userBlocks);
    }

    @Bean
    ListBlockedUsers listBlockedUsers(UserBlocks userBlocks) {
        return new ListBlockedUsers(userBlocks);
    }

    @Bean
    ReportTargets reportTargets(
            Teams teams,
            ResolveTeamInvite resolveTeamInvite,
            ResolveScheduleAccess resolveScheduleAccess,
            TeamScheduleRecords teamScheduleRecords,
            TimePolls timePolls,
            BlockedPeople blockedPeople,
            UserRepository users,
            UserEncounters userEncounters) {
        return new ModerationReportTargets(
                teams,
                resolveTeamInvite,
                resolveScheduleAccess,
                teamScheduleRecords,
                timePolls,
                blockedPeople,
                users,
                userEncounters);
    }

    /** 신고하기 — 볼 수 있는 남의 것만, 같은 대상을 24시간 안에 다시 신고하면 처음 줄로 합친다. */
    @Bean
    SubmitReport submitReport(Reports reports, ReportTargets reportTargets, SupportIntakes supportIntakes) {
        return new SubmitReport(reports, reportTargets, Clock.systemUTC(), supportIntakes.reports());
    }

    @Bean
    ListMyReports listMyReports(ReportInbox reportInbox) {
        return new ListMyReports(reportInbox);
    }

    /** 내 신고를 열면 읽은 것으로 적는다. 그 시각의 출처가 여기다. */
    @Bean
    GetMyReport getMyReport(ReportInbox reportInbox) {
        return new GetMyReport(reportInbox, Clock.systemUTC());
    }

    @Bean
    CountUnreadReports countUnreadReports(ReportInbox reportInbox) {
        return new CountUnreadReports(reportInbox);
    }

    @Bean
    TeamModerationEffects teamModerationEffects(SendPushNotification sendPushNotification, AfterCommit afterCommit) {
        return new TeamModerationPushes(sendPushNotification, afterCommit);
    }

    @Bean
    ListAdminTeams listAdminTeams(AdminTeamRepository adminTeamRepository) {
        return new ListAdminTeams(adminTeamRepository, Clock.systemUTC());
    }

    @Bean
    GetAdminTeam getAdminTeam(AdminTeamRepository adminTeamRepository, RecordAdminAction recordAdminAction) {
        return new GetAdminTeam(adminTeamRepository, recordAdminAction, Clock.systemUTC());
    }

    /** 모임 숨기기·풀기 — 숨김 칸·일정 숨김·감사 로그가 한 트랜잭션이고 알림은 커밋 뒤다. */
    @Bean
    ModerateTeam moderateTeam(
            AdminTeamRepository adminTeamRepository,
            TeamModerationEffects teamModerationEffects,
            RecordAdminAction recordAdminAction) {
        return new ModerateTeam(adminTeamRepository, teamModerationEffects, recordAdminAction, Clock.systemUTC());
    }

    /** 신고한 사람에게 "신고를 처리했어요." — 커밋 뒤, 한 사람에게 한 번. */
    @Bean
    ReporterNotices reporterNotices(
            SendPushNotification sendPushNotification,
            AfterCommit afterCommit,
            SupportAwareNotices supportAwareNotices) {
        return supportAwareNotices.around(new ReportResolvedPushes(sendPushNotification, afterCommit));
    }

    @Bean
    ListAdminReports listAdminReports(AdminReportRepository adminReportRepository) {
        return new ListAdminReports(adminReportRepository, Clock.systemUTC());
    }

    @Bean
    GetAdminReport getAdminReport(AdminReportRepository adminReportRepository, RecordAdminAction recordAdminAction) {
        return new GetAdminReport(adminReportRepository, recordAdminAction);
    }

    /** 신고 처리 — 조치·같은 대상 신고 닫기·감사 로그가 한 트랜잭션이고 알림은 커밋 뒤다. */
    @Bean
    ResolveReport resolveReport(
            AdminReportRepository adminReportRepository,
            SuspendUser suspendUser,
            ModerateTeam moderateTeam,
            ReporterNotices reporterNotices,
            RecordAdminAction recordAdminAction) {
        return new ResolveReport(
                adminReportRepository,
                suspendUser,
                moderateTeam,
                reporterNotices,
                recordAdminAction,
                Clock.systemUTC());
    }

    /** 운영 상태판의 워커 표 — 이 서버가 아는 워커 전부에 줄을 세우고 기록을 채운다(VIEWER 이상). */
    @Bean
    ListWorkerRuns listWorkerRuns(KnownWorkers knownWorkers, WorkerRunRepository workerRunRepository) {
        return new ListWorkerRuns(knownWorkers, workerRunRepository, Clock.systemUTC());
    }

    /** 워커 표의 실패 이력은 7일만 둔다. */
    @Bean
    PruneWorkerRunFailures pruneWorkerRunFailures(WorkerRunRepository workerRunRepository) {
        return new PruneWorkerRunFailures(workerRunRepository, Clock.systemUTC());
    }

    @Bean
    ListOpsOperators listOpsOperators(OpsOperatorLinks opsOperatorLinks) {
        return new ListOpsOperators(opsOperatorLinks);
    }

    /** 운영 채널 짝 맺기 — 짝과 감사 로그가 한 트랜잭션이다. */
    @Bean
    LinkOpsOperator linkOpsOperator(
            AdminRepository adminRepository, OpsOperatorLinks opsOperatorLinks, RecordAdminAction recordAdminAction) {
        return new LinkOpsOperator(adminRepository, opsOperatorLinks, recordAdminAction, Clock.systemUTC());
    }

    @Bean
    UnlinkOpsOperator unlinkOpsOperator(OpsOperatorLinks opsOperatorLinks, RecordAdminAction recordAdminAction) {
        return new UnlinkOpsOperator(opsOperatorLinks, recordAdminAction);
    }

    @Bean
    GetAdminSupportCase getAdminSupportCase(AdminSupportCaseRepository adminSupportCaseRepository) {
        return new GetAdminSupportCase(adminSupportCaseRepository);
    }

    @Bean
    ListAdminAuditLogs listAdminAuditLogs(AdminAuditLogQueries adminAuditLogQueries) {
        return new ListAdminAuditLogs(adminAuditLogQueries);
    }

    /** 분석 › 모임 — 만들기·참여·모임 일정·일정 조율 퍼널. 마지막 단계는 모임 표에서 센다. */
    @Bean
    GetTeamFunnels getTeamFunnels(
            BehaviorEventRepository behaviorEvents,
            FunnelRepository funnel,
            TeamFunnelServerCounts teamFunnelServerCounts) {
        return new GetTeamFunnels(behaviorEvents, funnel, teamFunnelServerCounts);
    }

    /** 모임 현황. "한도에 닿은 사람"의 한도는 무료 요금제의 모임 수다. */
    @Bean
    GetTeamStats getTeamStats(TeamStatsRepository teamStatsRepository, PlanProperties plans) {
        return new GetTeamStats(teamStatsRepository, plans.free().maxTeams(), Clock.systemUTC());
    }

    @Bean
    GetModerationStats getModerationStats(ModerationStatsRepository moderationStatsRepository) {
        return new GetModerationStats(moderationStatsRepository, Clock.systemUTC());
    }

    // ── 에이전트(domain:assistant) ─────────────────────────────────────────────────────────────────────
    // 모델은 판단만 하고 실행·권한·멈추기는 서버가 한다. 도구는 앱 화면이 쓰는 유스케이스를 같은 권한 검사로 부르고, 일정을 바꾸는
    // 도구는 제안만 만든다. 안내 에이전트가 말을 받아 일정 에이전트에게 맡긴다(한 겹).

    @Bean
    RegistryAgentPrompts agentPrompts(PromptRegistry promptRegistry, UserTimezoneResolver interpretationTimezones) {
        return new RegistryAgentPrompts(promptRegistry, interpretationTimezones, Clock.systemUTC());
    }

    /** AI 변경 카드가 성격을 바꿀 때 사라지는 것 — 종류 바꾸기 확인 창과 같은 규칙. */
    @Bean
    ScheduleKindChanges scheduleKindChanges(
            RecommendCategory recommendCategory,
            ScheduleCategoryRepository scheduleCategories,
            ScheduleSteps steps,
            CourseStops courseStops) {
        return new ScheduleKindChanges(
                new ProposalCategoryNames(recommendCategory), scheduleCategories, steps, courseStops::count);
    }

    @Bean
    ProposalDesk agentProposalDesk(
            ScheduleInterpretationService scheduleInterpretationService,
            UserTimezoneResolver interpretationTimezones,
            InterpretationJobRepository interpretationJobRepository,
            IntegrationRoomRepository integrationRooms,
            InterpretationImageResolver images,
            RosterShiftWrites agentRosterShiftWrites) {
        return new ProposalDesk(
                scheduleInterpretationService,
                interpretationTimezones,
                new MessengerRooms(interpretationJobRepository, new IntegrationRoomNames(integrationRooms)),
                new TurnPhotos(interpretationJobRepository, images),
                agentRosterShiftWrites);
    }

    // 근무는 일정 쪽 쓰기 도구로 다루지 않는다 — 멤버는 근무 바꾸기, 모임장은 칸 바꾸기 카드로 가리킨다.
    @Bean
    RosterShiftWrites agentRosterShiftWrites(ViewSchedule viewSchedule, Rosters rosters, RosterTeams rosterTeams) {
        return new RosterShiftWrites(viewSchedule, rosters, rosterTeams);
    }

    // 확인 카드 — 되돌리기 어렵거나 남에게 닿는 일(모임 관리)은 도구가 카드만 남기고, 사람이 누르면 그 사람으로 실행한다. 관리 도구가
    // 곧 그 카드의 실행기라 묶음은 도구를 늦게 받는다(TeamDesk → ObjectProvider).

    /** 바로 한 일의 되돌리기 기한은 제안 되돌리기와 같은 값이다(interpretation.undo-window, 기본 7일). */
    @Bean
    PendingActions pendingActions(
            PendingActionStore pendingActionStore,
            List<ActionHandler> actionHandlers,
            @Value("${ai.action.ttl}") Duration actionTtl,
            @Value("${interpretation.undo-window}") Duration undoWindow) {
        return new PendingActions(
                pendingActionStore,
                actionHandlers,
                Clock.systemUTC(),
                actionTtl,
                new LastingActionFailures(),
                undoWindow);
    }

    /** 확인 카드 대신 바로 해도 되는 일의 표와 가름 — 일정 제안과 같은 자동화 설정을 읽는다. */
    @Bean
    AutoApply agentAutoApply(GetAutomationSettings getAutomationSettings) {
        return new AutoApply(getAutomationSettings);
    }

    /** 이름으로 사람을 고르는 모임 카드의 막이 — 말에 모임이 없고 그 사람이 내가 이끄는 모임 둘 이상에 있으면 묻게 한다. */
    @Bean
    SeveralGroups agentSeveralGroups(ListMyTeams listMyTeams, ConversationRefs conversationRefs) {
        return new SeveralGroups(
                userId -> listMyTeams.list(userId).teams().stream()
                        .filter(TeamDetail::isOwner)
                        .map(TeamDetail::team)
                        .toList(),
                conversationRefs);
    }

    // 근무 에이전트(기획 2026-10-30) — 읽기 도구는 바로, 남에게 닿는 일은 카드. 모든 판단은 앱의 근무표 화면과 같은 유스케이스를 누른 사람으로
    // 부른다(같은 권한·같은 검사). 카드 도구가 곧 그 카드의 실행기라 묶음은 늦게 받는다.

    @Bean
    RosterDesk agentRosterDesk(
            ListMyTeams listMyTeams,
            ListRosterCards listRosterCards,
            Rosters rosters,
            RosterTeams rosterTeams,
            ScheduleMembers scheduleMembers,
            RosterBlocks rosterBlocks,
            UserTimezoneResolver interpretationTimezones,
            ObjectProvider<PendingActions> pendingActions,
            ObjectMapper objectMapper) {
        return new RosterDesk(
                userId -> listMyTeams.list(userId).teams().stream()
                        .map(detail -> new RosterDesk.TeamLabel(
                                detail.team().id(),
                                detail.team().name() == null
                                        ? ""
                                        : detail.team().name()))
                        .toList(),
                listRosterCards,
                rosters,
                rosterTeams,
                scheduleMembers::nicknamesOf,
                rosterBlocks,
                interpretationTimezones::timezoneOf,
                pendingActions::getObject,
                objectMapper,
                Clock.systemUTC());
    }

    /** 이 사람의 근무표 일(수만) — 앞문의 문턱과 안내 지시문 끝 줄(실측 10-31: 맥락 없는 근무 말 11건). */
    @Bean
    RosterTurnContext agentRosterTurnContext(
            RosterDesk agentRosterDesk,
            Rosters rosters,
            RosterTeams rosterTeams,
            RosterSwaps rosterSwaps,
            ViewRosterSwaps viewRosterSwaps,
            AskRosterMember askRosterMember) {
        return new RosterTurnContext(
                agentRosterDesk::teamsOf,
                rosters,
                rosterTeams,
                rosterSwaps,
                viewRosterSwaps,
                askRosterMember,
                Clock.systemUTC());
    }

    /** 근무표 만들기 세션(기획 7-2절) — 대화 한 줄기에 하나, 마지막으로 고친 때부터 {@code ai.roster-session.ttl}(24시간) 산다. */
    @Bean
    RosterSessions agentRosterSessions(
            ConversationDrafts conversationDrafts, @Value("${ai.roster-session.ttl}") Duration rosterSessionTtl) {
        return new RosterSessions(conversationDrafts, rosterSessionTtl);
    }

    @Bean
    RosterSessionDesk agentRosterSessionDesk(
            RosterDesk agentRosterDesk,
            RosterSessions agentRosterSessions,
            RosterTeams rosterTeams,
            ListRosterTemplates listRosterTemplates,
            Rosters rosters,
            RosterHolidays rosterHolidays,
            RosterLimits rosterLimits) {
        return new RosterSessionDesk(
                agentRosterDesk,
                agentRosterSessions,
                rosterTeams,
                listRosterTemplates,
                rosters,
                rosterHolidays,
                rosterLimits);
    }

    /** 근무 에이전트가 개인 근무·연장을 다루는 자리(2026-11-01) — 내 근무 종류와 내 근무(개인·배정된 모임 근무)를 앱과 같은 저장소에서 읽는다. */
    @Bean
    ShiftDesk agentShiftDesk(
            ShiftTypes shiftTypes, ScheduleRepository scheduleRepository, Rosters rosters, RosterDesk agentRosterDesk) {
        return new ShiftDesk(shiftTypes, scheduleRepository, rosters, agentRosterDesk);
    }

    /** 말로 개인 근무 넣기 — 근무 종류 하나에 카드 한 장, 누르면 앱의 근무 넣기와 같은 유스케이스(개인 근무 서버 설계 8-2·8-3). */
    @Bean
    ProposeShiftsTool proposeShiftsTool(
            ShiftDesk agentShiftDesk,
            ShiftDays shiftDays,
            CreateShiftSchedules createShiftSchedules,
            DeleteSchedule deleteSchedule,
            ShiftBatchLimit shiftBatchLimit,
            AutoApply agentAutoApply) {
        return new ProposeShiftsTool(
                agentShiftDesk, shiftDays, createShiftSchedules, deleteSchedule, shiftBatchLimit, agentAutoApply);
    }

    /** 근무 시간대 저장 확인 카드 — 설정이라 늘 카드, 누르면 앱의 근무 시간대 저장과 같은 유스케이스. */
    @Bean
    ProposeShiftTypesTool proposeShiftTypesTool(
            ShiftDesk agentShiftDesk,
            ListCategoryShiftTypes listCategoryShiftTypes,
            ReplaceCategoryShiftTypes replaceCategoryShiftTypes) {
        return new ProposeShiftTypesTool(agentShiftDesk, listCategoryShiftTypes, replaceCategoryShiftTypes);
    }

    /** 말로 연장 남기기 — 앱의 연장 입력 창과 같은 {@link RecordShiftOvertime}(연장 기획 5절, 2026-11-01). */
    @Bean
    ProposeShiftOvertimeTool proposeShiftOvertimeTool(
            ShiftDesk agentShiftDesk,
            RecordShiftOvertime recordShiftOvertime,
            ShiftOvertimes shiftOvertimes,
            AutoApply agentAutoApply) {
        return new ProposeShiftOvertimeTool(
                agentShiftDesk, recordShiftOvertime, shiftOvertimes, agentAutoApply, Clock.systemUTC());
    }

    /** 근무 에이전트의 읽기 도구와 세션 도구(카드를 내지 않는 것) — 관문이 함께 든다. */
    @Bean
    RosterDesk.ReadTools agentRosterReadTools(
            RosterDesk agentRosterDesk,
            ShiftDesk agentShiftDesk,
            ShiftOvertimes shiftOvertimes,
            RosterSessionDesk agentRosterSessionDesk,
            ViewPublishedRoster viewPublishedRoster,
            ViewRosters viewRosters,
            CheckRoster checkRoster,
            ViewRosterRequests viewRosterRequests,
            SubmitRosterRequest submitRosterRequest,
            ViewRosterSwaps viewRosterSwaps,
            RequestRosterSwap requestRosterSwap,
            AskRosterMember askRosterMember) {
        return new RosterDesk.ReadTools(List.of(
                new ListRostersTool(agentRosterDesk),
                new ListMyShiftsTool(agentRosterDesk, viewPublishedRoster, Clock.systemUTC()),
                new GetRosterDayTool(agentRosterDesk, viewPublishedRoster),
                new GetRosterStatusTool(
                        agentRosterDesk,
                        viewRosters,
                        checkRoster,
                        viewRosterRequests,
                        viewRosterSwaps,
                        viewPublishedRoster,
                        askRosterMember),
                new RosterSessionStartTool(agentRosterSessionDesk),
                new RosterSessionSetTool(agentRosterSessionDesk),
                new RosterSessionBackTool(agentRosterSessionDesk),
                new ListRosterCandidatesTool(agentRosterDesk, checkRoster),
                new GetRosterRequestsTool(agentRosterDesk, viewRosterRequests, submitRosterRequest),
                new ListMyRosterSwapsTool(agentRosterDesk, viewRosterSwaps, askRosterMember),
                new ListRosterSwapApprovalsTool(agentRosterDesk, viewRosterSwaps),
                new ListSwapCandidatesTool(agentRosterDesk, viewPublishedRoster, requestRosterSwap),
                new ListShiftTypesTool(agentShiftDesk),
                new GetShiftTotalsTool(agentShiftDesk, shiftOvertimes, Clock.systemUTC())));
    }

    @Bean
    RosterDesk.ChoiceCards rosterChoiceCards() {
        return new RosterDesk.ChoiceCards();
    }

    /** 근무 현황 조각 — 보기만 하는 조각이라 끝난 것으로 남는다. */
    @Bean
    GetRosterStatusTool.OverviewCards rosterOverviewCards() {
        return new GetRosterStatusTool.OverviewCards();
    }

    /** 근무표 만들기 세션의 보이는 조각 셋(적용되는 근무 규칙·근무 조건 브리핑·근무할 멤버). */
    @Bean
    ActionHandler rosterSessionRuleCards() {
        return RosterSessionCards.all().get(0);
    }

    @Bean
    ActionHandler rosterSessionBriefCards() {
        return RosterSessionCards.all().get(1);
    }

    @Bean
    ActionHandler rosterSessionMemberCards() {
        return RosterSessionCards.all().get(2);
    }

    /** 근무 규칙 확인 카드(1-e) — 앱의 근무 규칙 폼과 같은 저장. */
    @Bean
    RosterRuleConfirmTool rosterRuleConfirmTool(
            RosterSessionDesk agentRosterSessionDesk, SaveRosterTemplate saveRosterTemplate) {
        return new RosterRuleConfirmTool(agentRosterSessionDesk, saveRosterTemplate);
    }

    /** 근무표 확인 카드(5) — 만들기와 신청 열기·다듬기 시작을 한 트랜잭션에. */
    @Bean
    RosterConfirmTool rosterConfirmTool(
            RosterSessionDesk agentRosterSessionDesk,
            CreateRoster createRoster,
            CheckRoster checkRoster,
            RosterRequestWindow rosterRequestWindow,
            StartRosterEditing startRosterEditing,
            PlatformTransactionManager transactionManager) {
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        return new RosterConfirmTool(
                agentRosterSessionDesk,
                createRoster,
                checkRoster,
                rosterRequestWindow,
                startRosterEditing,
                work -> transactions.execute(status -> work.get()));
    }

    @Bean
    ProposeRosterRequestTool proposeRosterRequestTool(
            RosterDesk agentRosterDesk, SubmitRosterRequest submitRosterRequest, AutoApply agentAutoApply) {
        return new ProposeRosterRequestTool(agentRosterDesk, submitRosterRequest, agentAutoApply);
    }

    @Bean
    ProposeRosterCellsTool proposeRosterCellsTool(
            RosterDesk agentRosterDesk,
            ViewRosters viewRosters,
            ViewPublishedRoster viewPublishedRoster,
            EditRosterCells editRosterCells,
            CheckRoster checkRoster) {
        return new ProposeRosterCellsTool(
                agentRosterDesk, viewRosters, viewPublishedRoster, editRosterCells, checkRoster);
    }

    @Bean
    ProposeRosterActionTool proposeRosterActionTool(
            RosterDesk agentRosterDesk,
            ViewRosterRequests viewRosterRequests,
            RosterRequestWindow rosterRequestWindow,
            StartRosterSolve startRosterSolve,
            CheckRoster checkRoster,
            PublishRoster publishRoster,
            DeleteRoster deleteRoster,
            ViewPublishedRoster viewPublishedRoster) {
        return new ProposeRosterActionTool(
                agentRosterDesk,
                viewRosterRequests,
                rosterRequestWindow,
                startRosterSolve,
                checkRoster,
                publishRoster,
                deleteRoster,
                viewPublishedRoster,
                Clock.systemUTC());
    }

    @Bean
    ProposeRosterDeadlineTool proposeRosterDeadlineTool(
            RosterDesk agentRosterDesk, ViewRosterRequests viewRosterRequests, UpdateRoster updateRoster) {
        return new ProposeRosterDeadlineTool(agentRosterDesk, viewRosterRequests, updateRoster, Clock.systemUTC());
    }

    @Bean
    ProposeRosterGuestTool proposeRosterGuestTool(
            RosterDesk agentRosterDesk,
            ViewRosters viewRosters,
            EditRosterMembers editRosterMembers,
            RosterLimits rosterLimits) {
        return new ProposeRosterGuestTool(agentRosterDesk, viewRosters, editRosterMembers, rosterLimits);
    }

    @Bean
    ProposeRosterGuestConversionTool proposeRosterGuestConversionTool(
            RosterDesk agentRosterDesk, ViewRosters viewRosters, ConvertRosterGuest convertRosterGuest) {
        return new ProposeRosterGuestConversionTool(agentRosterDesk, viewRosters, convertRosterGuest);
    }

    @Bean
    ProposeRosterAskTool proposeRosterAskTool(
            RosterDesk agentRosterDesk,
            ViewRosters viewRosters,
            CheckRoster checkRoster,
            AskRosterMember askRosterMember) {
        return new ProposeRosterAskTool(agentRosterDesk, viewRosters, checkRoster, askRosterMember);
    }

    @Bean
    ProposeRosterSwapDecisionTool proposeRosterSwapDecisionTool(
            RosterDesk agentRosterDesk, ViewRosterSwaps viewRosterSwaps, AnswerRosterSwap answerRosterSwap) {
        return new ProposeRosterSwapDecisionTool(agentRosterDesk, viewRosterSwaps, answerRosterSwap);
    }

    @Bean
    ProposeRosterSwapTool proposeRosterSwapTool(
            RosterDesk agentRosterDesk, ViewPublishedRoster viewPublishedRoster, RequestRosterSwap requestRosterSwap) {
        return new ProposeRosterSwapTool(agentRosterDesk, viewPublishedRoster, requestRosterSwap);
    }

    @Bean
    ProposeRosterSwapAnswerTool proposeRosterSwapAnswerTool(
            RosterDesk agentRosterDesk, ViewRosterSwaps viewRosterSwaps, AnswerRosterSwap answerRosterSwap) {
        return new ProposeRosterSwapAnswerTool(agentRosterDesk, viewRosterSwaps, answerRosterSwap);
    }

    @Bean
    ProposeRosterAskAnswerTool proposeRosterAskAnswerTool(RosterDesk agentRosterDesk, AskRosterMember askRosterMember) {
        return new ProposeRosterAskAnswerTool(agentRosterDesk, askRosterMember, Clock.systemUTC());
    }

    @Bean
    ProposeRosterOwnerAlertTool proposeRosterOwnerAlertTool(
            RosterDesk agentRosterDesk,
            ViewPublishedRoster viewPublishedRoster,
            RequestRosterSwap requestRosterSwap,
            ViewRosterSwaps viewRosterSwaps,
            AnswerRosterSwap answerRosterSwap) {
        return new ProposeRosterOwnerAlertTool(
                agentRosterDesk, viewPublishedRoster, requestRosterSwap, viewRosterSwaps, answerRosterSwap);
    }

    @Bean
    TeamDesk agentTeamDesk(GetTeam getTeam, ObjectProvider<PendingActions> pendingActions) {
        return new TeamDesk(getTeam, pendingActions::getObject);
    }

    @Bean
    ProposeCreateTeamTool proposeCreateTeamTool(
            TeamDesk agentTeamDesk,
            ContentFilter contentFilter,
            CreateTeam createTeam,
            DeleteTeam deleteTeam,
            ObjectMapper objectMapper,
            AutoApply agentAutoApply) {
        return new ProposeCreateTeamTool(
                agentTeamDesk, contentFilter, createTeam, deleteTeam, objectMapper, agentAutoApply);
    }

    @Bean
    ProposeEditTeamTool proposeEditTeamTool(
            TeamDesk agentTeamDesk, ContentFilter contentFilter, EditTeam editTeam, ObjectMapper objectMapper) {
        return new ProposeEditTeamTool(agentTeamDesk, contentFilter, editTeam, objectMapper);
    }

    /** Omni로 설정 바꾸기(2026-10-29) — 읽기 도구와 카드 도구가 함께 쓰는 지금 값·고를 수 있는 값. */
    @Bean
    SettingsDesk agentSettingsDesk(
            GetNotificationSettings getNotificationSettings,
            GetAutomationSettings getAutomationSettings,
            GetUserProfile getUserProfile,
            ListColorThemes listColorThemes) {
        return new SettingsDesk(getNotificationSettings, getAutomationSettings, getUserProfile, listColorThemes);
    }

    @Bean
    ProposeSettingsTool proposeSettingsTool(
            SettingsDesk agentSettingsDesk,
            ContentFilter contentFilter,
            UpdateNotificationSettings updateNotificationSettings,
            UpdateAutomationSettings updateAutomationSettings,
            ChangeUserTimezone changeUserTimezone,
            ChangeNickname changeNickname,
            ObjectProvider<PendingActions> pendingActions,
            ObjectMapper objectMapper) {
        return new ProposeSettingsTool(
                agentSettingsDesk,
                contentFilter,
                updateNotificationSettings,
                updateAutomationSettings,
                changeUserTimezone,
                changeNickname,
                pendingActions::getObject,
                objectMapper);
    }

    @Bean
    ProposeTeamInviteTool proposeTeamInviteTool(
            TeamDesk agentTeamDesk,
            GetTeamInvite getTeamInvite,
            RenewTeamInvite renewTeamInvite,
            TeamProperties teamProperties,
            ObjectMapper objectMapper) {
        return new ProposeTeamInviteTool(agentTeamDesk, getTeamInvite, renewTeamInvite, teamProperties, objectMapper);
    }

    @Bean
    ProposeJoinDecisionTool proposeJoinDecisionTool(
            TeamDesk agentTeamDesk,
            ListJoinRequests listJoinRequests,
            AcceptJoinRequest acceptJoinRequest,
            DeclineJoinRequest declineJoinRequest,
            ScheduleMembers scheduleMembers,
            ObjectMapper objectMapper,
            SeveralGroups agentSeveralGroups) {
        return new ProposeJoinDecisionTool(
                agentTeamDesk,
                listJoinRequests,
                acceptJoinRequest,
                declineJoinRequest,
                scheduleMembers,
                objectMapper,
                agentSeveralGroups);
    }

    @Bean
    ProposeRemoveMemberTool proposeRemoveMemberTool(
            TeamDesk agentTeamDesk,
            AskedTeamMembers askedTeamMembers,
            KickTeamMember kickTeamMember,
            ObjectMapper objectMapper,
            SeveralGroups agentSeveralGroups) {
        return new ProposeRemoveMemberTool(
                agentTeamDesk, askedTeamMembers, kickTeamMember, objectMapper, agentSeveralGroups);
    }

    @Bean
    ProposeTimePollTool proposeTimePollTool(
            AvailableTeams availableTeams,
            TeamDirectory teamDirectory,
            ListTeamTimePolls listTeamTimePolls,
            TeamDesk agentTeamDesk,
            AskedTeamMembers askedTeamMembers,
            CreateTimePoll createTimePoll,
            ContentFilter contentFilter,
            UserTimezoneResolver interpretationTimezones,
            ObjectMapper objectMapper) {
        return new ProposeTimePollTool(
                availableTeams,
                teamDirectory,
                listTeamTimePolls,
                agentTeamDesk,
                askedTeamMembers,
                createTimePoll,
                contentFilter,
                interpretationTimezones,
                Clock.systemUTC(),
                objectMapper);
    }

    @Bean
    ProposeDeleteTeamTool proposeDeleteTeamTool(
            TeamDesk agentTeamDesk, DeleteTeam deleteTeam, ObjectMapper objectMapper) {
        return new ProposeDeleteTeamTool(agentTeamDesk, deleteTeam, objectMapper);
    }

    // 메모 카드 — [메모에 넣기]와 "이 메모 말씀이세요?". 메모 얘기 없이 한 말을 짐작해 메모를 바꾸지 않고 사람이 누르게 한다.

    @Bean
    ProposeMemoTool proposeMemoTool(
            ObjectProvider<PendingActions> pendingActions, WriteMemo writeMemo, ObjectMapper objectMapper) {
        return new ProposeMemoTool(pendingActions::getObject, writeMemo, objectMapper);
    }

    // 카드 없이 바로 쓰는 메모 고치기 — 남의 글을 읽은 턴에는 같은 일을 하는 카드가 되어 그 카드의 실행기이기도 하다.
    @Bean
    EditMemoTool editMemoTool(
            ObjectProvider<PendingActions> pendingActions,
            GetMemo getMemo,
            EditMemo editMemo,
            ObjectMapper objectMapper) {
        return new EditMemoTool(pendingActions::getObject, getMemo, editMemo, objectMapper);
    }

    // 모임 일정 숨기기 — 메모 고치기와 같이, 남의 글을 읽은 턴에는 카드가 된다.
    @Bean
    SetTeamScheduleHiddenTool setTeamScheduleHiddenTool(
            ObjectProvider<PendingActions> pendingActions,
            DismissTeamSchedule dismissTeamSchedule,
            ViewSchedule viewSchedule,
            ObjectMapper objectMapper) {
        return new SetTeamScheduleHiddenTool(
                pendingActions::getObject, dismissTeamSchedule, viewSchedule, objectMapper);
    }

    @Bean
    ProposeMemoDoneTool proposeMemoDoneTool(
            ObjectProvider<PendingActions> pendingActions,
            GetMemo getMemo,
            DeleteMemo deleteMemo,
            ObjectMapper objectMapper) {
        return new ProposeMemoDoneTool(pendingActions::getObject, getMemo, deleteMemo, objectMapper);
    }

    // 개인 일정 공유 카드 — 링크 만들기·자리 바꾸기·빼기·멈추기. 앱의 공유 화면처럼 주인만 하고, 누르면 그 사람으로 실행한다.
    // 카드 넷은 실행기이고, 모델은 propose_share 하나로 고른다.

    @Bean
    ShareDesk agentShareDesk(
            GetScheduleSharing getScheduleSharing,
            ViewSchedule viewSchedule,
            BlockedPeople blockedPeople,
            ObjectProvider<PendingActions> pendingActions) {
        return new ShareDesk(getScheduleSharing, viewSchedule, blockedPeople, pendingActions::getObject);
    }

    @Bean
    ShareLinkCard shareLinkCard(
            ShareDesk agentShareDesk,
            CreateShareLink createShareLink,
            ViewSchedule viewSchedule,
            ContentFilter contentFilter,
            SharingProperties sharingProperties,
            ObjectMapper objectMapper) {
        return new ShareLinkCard(
                agentShareDesk, createShareLink, viewSchedule, contentFilter, sharingProperties, objectMapper);
    }

    @Bean
    ShareRoleCard shareRoleCard(
            ShareDesk agentShareDesk, ManageScheduleMembers manageScheduleMembers, ObjectMapper objectMapper) {
        return new ShareRoleCard(agentShareDesk, manageScheduleMembers, objectMapper);
    }

    @Bean
    ShareRemoveCard shareRemoveCard(
            ShareDesk agentShareDesk, ManageScheduleMembers manageScheduleMembers, ObjectMapper objectMapper) {
        return new ShareRemoveCard(agentShareDesk, manageScheduleMembers, objectMapper);
    }

    @Bean
    ShareStopCard shareStopCard(ShareDesk agentShareDesk, StopSharing stopSharing, ObjectMapper objectMapper) {
        return new ShareStopCard(agentShareDesk, stopSharing, objectMapper);
    }

    /** 모델이 보는 공유 도구는 이것 하나다(2026-10-31 역할 점검 Q2) — 고른 일은 위 카드가 맡고, 카드 종류와 실행은 그대로다. */
    @Bean
    ProposeShareTool proposeShareTool(
            ShareLinkCard shareLinkCard,
            ShareRoleCard shareRoleCard,
            ShareRemoveCard shareRemoveCard,
            ShareStopCard shareStopCard) {
        return new ProposeShareTool(shareLinkCard, shareRoleCard, shareRemoveCard, shareStopCard);
    }

    // 일정 카드 — 완료 체크·지운 일정 되살리기·공유받은 일정 나가기. 앱의 같은 버튼과 같은 유스케이스를 누른 사람으로 부른다.

    @Bean
    ProposeCompleteTool proposeCompleteTool(
            ObjectProvider<PendingActions> pendingActions,
            ViewSchedule viewSchedule,
            ScheduleMembers scheduleMembers,
            EditSharedSchedule editSharedSchedule,
            CheckOccurrence checkOccurrence,
            UserTimezoneResolver interpretationTimezones,
            ObjectMapper objectMapper,
            AutoApply agentAutoApply) {
        return new ProposeCompleteTool(
                pendingActions::getObject,
                viewSchedule,
                scheduleMembers,
                editSharedSchedule,
                checkOccurrence,
                interpretationTimezones,
                objectMapper,
                agentAutoApply);
    }

    @Bean
    ProposeRestoreTool proposeRestoreTool(
            ObjectProvider<PendingActions> pendingActions,
            ScheduleProposalRepository scheduleProposalRepository,
            UndoScheduleProposal undoScheduleProposal,
            DeletedSchedules deletedSchedules,
            RestoreSchedule restoreSchedule,
            DeleteOrLeaveSchedule deleteOrLeaveSchedule,
            ObjectMapper objectMapper,
            AutoApply agentAutoApply) {
        return new ProposeRestoreTool(
                pendingActions::getObject,
                scheduleProposalRepository,
                undoScheduleProposal,
                deletedSchedules,
                restoreSchedule,
                deleteOrLeaveSchedule,
                objectMapper,
                agentAutoApply);
    }

    @Bean
    RestoreSchedule restoreSchedule(DeletedSchedules deletedSchedules) {
        return new RestoreSchedule(deletedSchedules);
    }

    @Bean
    ListDeletedSchedules listDeletedSchedules(DeletedSchedules deletedSchedules) {
        return new ListDeletedSchedules(deletedSchedules, Clock.systemUTC());
    }

    @Bean
    ProposeLeaveScheduleTool proposeLeaveScheduleTool(
            ObjectProvider<PendingActions> pendingActions,
            ViewSchedule viewSchedule,
            DeleteOrLeaveSchedule deleteOrLeaveSchedule,
            ObjectMapper objectMapper) {
        return new ProposeLeaveScheduleTool(
                pendingActions::getObject, viewSchedule, deleteOrLeaveSchedule, objectMapper);
    }

    // 모임 카드 — 일정 조율 답·관리, 모임 일정 참여 신청·신청 답, 모임 나가기·모임장 넘기기·되살리기. 남에게 알림이 가거나 되돌리기 어려운
    // 일이라 사람이 누른다.

    @Bean
    PollDesk agentPollDesk(ViewTimePoll viewTimePoll, UserTimezoneResolver interpretationTimezones) {
        return new PollDesk(viewTimePoll, interpretationTimezones);
    }

    @Bean
    ProposePollAnswerTool proposePollAnswerTool(
            ObjectProvider<PendingActions> pendingActions,
            PollDesk agentPollDesk,
            AnswerTimePoll answerTimePoll,
            RestoreTimePollAnswer restoreTimePollAnswer,
            ObjectMapper objectMapper,
            AutoApply agentAutoApply) {
        return new ProposePollAnswerTool(
                pendingActions::getObject,
                agentPollDesk,
                answerTimePoll,
                restoreTimePollAnswer,
                objectMapper,
                agentAutoApply);
    }

    @Bean
    ProposePollActionTool proposePollActionTool(
            ObjectProvider<PendingActions> pendingActions,
            PollDesk agentPollDesk,
            CloseTimePoll closeTimePoll,
            RemindTimePoll remindTimePoll,
            DecideTimePoll decideTimePoll,
            CancelTimePoll cancelTimePoll,
            ObjectMapper objectMapper) {
        return new ProposePollActionTool(
                pendingActions::getObject,
                agentPollDesk,
                closeTimePoll,
                remindTimePoll,
                decideTimePoll,
                cancelTimePoll,
                objectMapper,
                Clock.systemUTC());
    }

    @Bean
    ProposeTeamApplyTool proposeTeamApplyTool(
            ObjectProvider<PendingActions> pendingActions,
            ViewSchedule viewSchedule,
            ApplyToTeamSchedule applyToTeamSchedule,
            ObjectMapper objectMapper) {
        return new ProposeTeamApplyTool(pendingActions::getObject, viewSchedule, applyToTeamSchedule, objectMapper);
    }

    @Bean
    ProposeApplicationDecisionTool proposeApplicationDecisionTool(
            ObjectProvider<PendingActions> pendingActions,
            ViewTeamScheduleResponses viewTeamScheduleResponses,
            DecideTeamApplication decideTeamApplication,
            BlockedPeople blockedPeople,
            ObjectMapper objectMapper) {
        return new ProposeApplicationDecisionTool(
                pendingActions::getObject,
                viewTeamScheduleResponses,
                decideTeamApplication,
                blockedPeople,
                objectMapper);
    }

    @Bean
    ProposeLeaveTeamTool proposeLeaveTeamTool(
            TeamDesk agentTeamDesk, PreviewLeaveTeam previewLeaveTeam, LeaveTeam leaveTeam, ObjectMapper objectMapper) {
        return new ProposeLeaveTeamTool(agentTeamDesk, previewLeaveTeam, leaveTeam, objectMapper);
    }

    @Bean
    ProposeTransferOwnerTool proposeTransferOwnerTool(
            TeamDesk agentTeamDesk,
            AskedTeamMembers askedTeamMembers,
            TransferTeamOwnership transferTeamOwnership,
            ObjectMapper objectMapper,
            SeveralGroups agentSeveralGroups) {
        return new ProposeTransferOwnerTool(
                agentTeamDesk, askedTeamMembers, transferTeamOwnership, objectMapper, agentSeveralGroups);
    }

    @Bean
    ProposeRestoreTeamTool proposeRestoreTeamTool(
            TeamDesk agentTeamDesk, RestoreTeam restoreTeam, ObjectMapper objectMapper) {
        return new ProposeRestoreTeamTool(agentTeamDesk, restoreTeam, objectMapper);
    }

    /** 에이전트마다 모델 설정(ai.agents)이 있어야 기동한다 — 빠진 에이전트가 제공자의 다른 모델로 말없이 돌던 길을 지웠다(2026-10-28). */
    @Bean
    AgentCatalog agentCatalog(AiProperties aiProperties) {
        AgentCatalog catalog = agentCatalogOf();
        catalog.definitions().keySet().stream()
                .filter(key -> !aiProperties.agents().containsKey(key))
                .findFirst()
                .ifPresent(missing -> {
                    throw new IllegalStateException("no model settings for agent " + missing + " (ai.agents)");
                });
        return catalog;
    }

    private static AgentCatalog agentCatalogOf() {
        return AgentCatalog.of(
                AssistantAgents.GUIDE,
                AssistantAgents.GUIDE_READ_ONLY,
                AssistantAgents.SCHEDULE,
                AssistantAgents.TEAM,
                AssistantAgents.ROSTER,
                AssistantAgents.ANALYZE,
                AssistantAgents.MESSENGER);
    }

    @Bean
    ToolGate agentToolGate(
            ScheduleKindChanges scheduleKindChanges,
            ListScheduleOccurrences listScheduleOccurrences,
            SearchSchedules searchSchedules,
            ViewSchedule viewSchedule,
            ListHolidays listHolidays,
            ListMyTeams listMyTeams,
            AskedTeamMembers askedTeamMembers,
            TeamDirectory teamDirectory,
            ScheduleProposalRepository scheduleProposalRepository,
            ConversationRefs conversationRefs,
            ProposalDesk agentProposalDesk,
            RosterShiftWrites agentRosterShiftWrites,
            OpenInvites openInvites,
            AvailableTeams availableTeams,
            ScheduleInterpretationService scheduleInterpretationService,
            UserTimezoneResolver interpretationTimezones,
            ObjectMapper objectMapper,
            ObjectProvider<AgentRunner> agentRunner,
            TeamDesk agentTeamDesk,
            ListJoinRequests listJoinRequests,
            ScheduleMembers scheduleMembers,
            PendingActionStore pendingActionStore,
            List<ActionHandler> actionHandlers,
            InterpretationJobRepository interpretationJobRepository,
            AgentAnalysis agentAnalysis,
            RejectScheduleProposal rejectScheduleProposal,
            ListMemos listMemos,
            WriteMemo writeMemo,
            GetMemo getMemo,
            ShareDesk agentShareDesk,
            ProposeShareTool proposeShareTool,
            ProposeMemoTool proposeMemoTool,
            InterpretationQuota interpretationQuota,
            HeldInterpretations heldInterpretations,
            ListScheduleEditHistory listScheduleEditHistory,
            BlockedPeople blockedPeople,
            ListScheduleSteps listScheduleSteps,
            PollDesk agentPollDesk,
            ListTeamTimePolls listTeamTimePolls,
            ListTeamSchedules listTeamSchedules,
            ViewTeamScheduleResponses viewTeamScheduleResponses,
            DeletedSchedules deletedSchedules,
            ListDeletedSchedules listDeletedSchedules,
            ObjectProvider<PendingActions> pendingActions,
            CalendarViewLookup calendarViewLookup,
            CalendarViewRepository calendarViews,
            ScheduleRepository scheduleRepository,
            SettingsDesk agentSettingsDesk,
            ResolveScheduleAccess resolveScheduleAccess,
            RosterDesk.ReadTools agentRosterReadTools,
            Rosters rosters,
            RosterTeams rosterTeams,
            ViewRosterSwaps viewRosterSwaps,
            ShiftTypes shiftTypes,
            @Value("${interpretation.max-events}") int maxSuggestions,
            @Value("${interpretation.max-course-stops}") int maxCourseStops,
            InterpretationImageResolver agentPhotoResolver,
            Clock clock) {
        // 넣은 카드를 다시 가리키면 그 카드가 만든 일정으로 — 사람은 카드가 아니라 일정을 말한다(2026-10-28 실기기).
        SettledCards settledCards =
                new SettledCards(scheduleProposalRepository, scheduleRepository, viewSchedule, interpretationTimezones);
        // 새 일정 하나(메신저)와 여럿(일정 에이전트)이 같은 길이다 — 여럿은 항목마다 하나짜리를 부른다.
        ProposeCreateTool proposeCreateTool = new ProposeCreateTool(
                agentProposalDesk,
                listScheduleOccurrences,
                scheduleProposalRepository,
                objectMapper,
                maxCourseStops,
                clock);
        List<AgentTool> tools = new ArrayList<>(List.of(
                new ListSchedulesTool(listScheduleOccurrences, viewSchedule, interpretationTimezones, scheduleMembers),
                new SearchSchedulesTool(searchSchedules, viewSchedule, interpretationTimezones, scheduleMembers),
                new ListDeletedSchedulesTool(listDeletedSchedules, interpretationTimezones, scheduleMembers),
                new GetScheduleTool(viewSchedule, interpretationTimezones, scheduleMembers, listScheduleSteps),
                new FindFreeTimeTool(listScheduleOccurrences, interpretationTimezones),
                new ListHolidaysTool(listHolidays, interpretationTimezones),
                new ListTeamsTool(listMyTeams),
                new ListTeamMembersTool(askedTeamMembers),
                new ListOpenInvitesTool(openInvites, interpretationTimezones),
                proposeCreateTool,
                new ProposeCreatesTool(proposeCreateTool),
                new ProposeChangeTool(
                        agentProposalDesk,
                        objectMapper,
                        viewSchedule,
                        scheduleMembers,
                        scheduleKindChanges,
                        resolveScheduleAccess,
                        clock),
                new ProposeCancelTool(agentProposalDesk, objectMapper, resolveScheduleAccess),
                new ProposeStepsTool(agentProposalDesk, objectMapper),
                new ProposeRevisionTool(
                        scheduleInterpretationService, agentProposalDesk, objectMapper, settledCards, clock),
                new ProposeTeamEventTool(agentProposalDesk, availableTeams, objectMapper, maxCourseStops, clock),
                new ProposeInviteAnswerTool(openInvites, scheduleInterpretationService, interpretationTimezones),
                new DismissCardTool(rejectScheduleProposal, settledCards, pendingActions::getObject),
                new ShowSchedulesTool(calendarViewLookup, calendarViews, interpretationTimezones, scheduleMembers),
                new ListMemosTool(listMemos, interpretationTimezones),
                new WriteMemoTool(writeMemo, proposeMemoTool),
                new ListSharingTool(agentShareDesk),
                proposeShareTool,
                new ProposeCourseTool(agentProposalDesk, objectMapper),
                new GetUsageTool(interpretationQuota, interpretationTimezones),
                new GetSettingsTool(agentSettingsDesk),
                new GetEditHistoryTool(
                        listScheduleEditHistory, scheduleMembers, blockedPeople, interpretationTimezones),
                new ListHeldRequestsTool(heldInterpretations, interpretationTimezones),
                new ViewPhotosTool(interpretationJobRepository, agentPhotoResolver, clock),
                new ListTimePollsTool(listTeamTimePolls, agentPollDesk),
                new GetTimePollTool(agentPollDesk, blockedPeople),
                new ListTeamSchedulesTool(listTeamSchedules, interpretationTimezones),
                new GetTeamResponsesTool(viewTeamScheduleResponses, blockedPeople),
                new AskAgentTool(
                        AssistantAgents.TEAM,
                        "Hand group work (a new group schedule, an answer to a group invite) to the group agent. "
                                + "It finds the group and makes cards the user sends, then reports back in one line.",
                        "모임 일 맡기는 중",
                        agentRunner::getObject,
                        conversationRefs),
                new AskAgentTool(
                        AssistantAgents.ROSTER,
                        "Hand roster and shift work (근무표: shifts, requests, changing cells, publishing, shift swaps;"
                                + " the user's own shifts: putting them on the calendar, overtime, hour totals) to the"
                                + " roster agent. It finds the roster and people, answers or makes cards, then reports"
                                + " back in one line.",
                        "근무 일 맡기는 중",
                        agentRunner::getObject,
                        conversationRefs),
                new AskAgentTool(
                        AssistantAgents.SCHEDULE,
                        "Hand a task that adds, changes, cancels or adds sub-tasks, a memo, or sharing a schedule to the "
                                + "schedule agent. "
                                + "It looks up the right schedule and makes proposals, then reports back in one line.",
                        "일정 맡기는 중",
                        agentRunner::getObject,
                        conversationRefs)));
        tools.add(new ListJoinRequestsTool(agentTeamDesk, listJoinRequests, scheduleMembers));
        tools.addAll(agentRosterReadTools.tools());
        AnalysisDesk analysisDesk = new AnalysisDesk(
                interpretationJobRepository, agentAnalysis, agentRosterShiftWrites, interpretationTimezones);
        tools.add(new SuggestStepsTool(analysisDesk, objectMapper));
        tools.add(new SuggestNewTool(analysisDesk, interpretationTimezones, objectMapper));
        tools.add(new SuggestEditTool(analysisDesk, interpretationTimezones, objectMapper));
        tools.add(new SuggestCourseTool(analysisDesk, objectMapper));
        // 확인 카드를 남기는 관리 도구는 카드의 실행기이기도 하다 — 빈 하나가 두 자리에 든다.
        actionHandlers.stream()
                .filter(AgentTool.class::isInstance)
                .map(AgentTool.class::cast)
                .forEach(tools::add);
        return new ToolGate(
                tools,
                conversationRefs,
                AssistantVisibility.of(
                        viewSchedule,
                        teamDirectory,
                        scheduleProposalRepository,
                        pendingActionStore,
                        getMemo,
                        interpretationJobRepository,
                        agentPollDesk,
                        deletedSchedules,
                        rosters,
                        rosterTeams,
                        viewRosterSwaps,
                        shiftTypes),
                new LoggedToolCalls(),
                objectMapper,
                maxSuggestions,
                List.of(settledCards.cardAsSchedule()));
    }

    @Bean
    AgentRunner agentRunner(
            AgentModel agentModel,
            AiUsageLedger aiUsageLedger,
            RegistryAgentPrompts agentPrompts,
            ToolGate agentToolGate,
            InterpretationEventPublisher interpretationEventPublisher,
            AgentCatalog agentCatalog,
            RosterSessionDesk agentRosterSessionDesk,
            RosterTurnContext agentRosterTurnContext,
            UserTimezoneResolver interpretationTimezones) {
        return new AgentRunner(
                new RecordingAgentModel(agentModel, aiUsageLedger, agentPrompts, agentCatalog, Clock.systemUTC()),
                agentToolGate,
                // 근무 에이전트는 매 턴 이 대화의 근무표 만들기 세션을, 안내는 이 사람의 근무표 일(수만)을 지시문 끝에 받는다.
                new RosterContextPrompts(
                        new RosterSessionPrompts(
                                agentPrompts,
                                agentRosterSessionDesk,
                                context -> interpretationTimezones.timezoneOf(
                                        context.principal().userId())),
                        agentRosterTurnContext),
                (context, label) -> context.requestId()
                        .ifPresent(jobId -> interpretationEventPublisher.publish(
                                InterpretationEvent.progress(context.principal().userId(), jobId, label))),
                new ClaimedCardCheck());
    }

    @Bean
    AnswerTurn answerTurn(
            ConversationStore conversationStore,
            AgentRunner agentRunner,
            AgentCatalog agentCatalog,
            @Value("${ai.conversation.continuation-gap}") Duration continuationGap,
            @Value("${ai.conversation.history-chars}") int historyChars,
            @Value("${ai.conversation.cut-below}") double cutBelow,
            @Value("${ai.conversation.history-tool-result-chars}") int historyToolResultChars,
            DecisionGateway decisionGateway,
            AiUsageLedger aiUsageLedger,
            PromptRegistry promptRegistry,
            ToolGate agentToolGate,
            RosterTurnContext agentRosterTurnContext,
            RosterSessions agentRosterSessions,
            RosterDesk agentRosterDesk,
            AgentTurnStore agentTurnStore,
            RegistryAgentPrompts agentPrompts) {
        return new AnswerTurn(
                new OpenConversation(
                        conversationStore,
                        Clock.systemUTC(),
                        continuationGap,
                        historyChars,
                        new ToolResultCompaction(historyToolResultChars)),
                conversationStore,
                agentRunner,
                agentCatalog,
                Clock.systemUTC(),
                new JevTurnRouter(
                                new RecordingDecisionGateway(decisionGateway, aiUsageLedger, Clock.systemUTC()),
                                promptRegistry,
                                userId -> agentRosterTurnContext.of(userId).isPresent(),
                                agentRosterSessions::openIn,
                                userId -> agentRosterDesk.teamsOf(userId).stream()
                                        .map(RosterDesk.TeamLabel::name)
                                        .toList())
                        .cutBelow(cutBelow),
                agentToolGate,
                new RecordingAgentTurns(agentTurnStore, agentPrompts, agentCatalog));
    }
}
