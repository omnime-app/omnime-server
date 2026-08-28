package com.jaeychoi.omnime.app.api.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.jaeychoi.omnime.domain.interpretation.AiGateway;
import com.jaeychoi.omnime.domain.interpretation.ScheduleInterpretationService;
import com.jaeychoi.omnime.domain.user.SignInWithSocialIdToken;
import com.jaeychoi.omnime.domain.user.SignUpWithSignupToken;
import com.jaeychoi.omnime.domain.user.SignupTokenService;
import com.jaeychoi.omnime.domain.user.SocialIdTokenVerifier;
import com.jaeychoi.omnime.domain.user.TokenIssuer;
import com.jaeychoi.omnime.domain.user.UserRepository;

@Configuration
public class DomainConfig {

    @Bean
    ScheduleInterpretationService scheduleInterpretationService(AiGateway aiGateway) {
        return new ScheduleInterpretationService(aiGateway);
    }

    @Bean
    SignInWithSocialIdToken signInWithSocialIdToken(
            SocialIdTokenVerifier verifier,
            UserRepository users,
            TokenIssuer tokenIssuer,
            SignupTokenService signupTokens) {
        return new SignInWithSocialIdToken(verifier, users, tokenIssuer, signupTokens);
    }

    @Bean
    SignUpWithSignupToken signUpWithSignupToken(
            SignupTokenService signupTokens, UserRepository users, TokenIssuer tokenIssuer) {
        return new SignUpWithSignupToken(signupTokens, users, tokenIssuer);
    }
}
