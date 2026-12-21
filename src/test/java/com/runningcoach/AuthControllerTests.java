package com.runningcoach;

import java.util.Optional;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.runningcoach.model.AthleteSession;
import com.runningcoach.service.AuthService;
import com.runningcoach.service.GoogleIdentityVerifier.GoogleVerificationUnavailableException;
import com.runningcoach.service.GoogleIdentityVerifier.InvalidGoogleCredentialException;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.sql.init.mode=never")
class AuthControllerTests {
	@MockitoBean AuthService auth;
	@Autowired WebApplicationContext context;
	private MockMvc mvc;

	@BeforeEach
	void setup() {
		mvc = MockMvcBuilders.webAppContextSetup(context).build();
	}

	@Test
	void rejectsMissingOrInvalidCredentialBodies() throws Exception {
		for (String body : new String[] {"{}", "{\"credential\":null}", "{\"credential\":123}",
				"{\"credential\":{}}", "{\"credential\":\" \"}"}) {
			mvc.perform(post("/api/auth/session").header("Origin", "http://localhost:5173")
					.contentType(MediaType.APPLICATION_JSON).content(body))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.error").value("Google credential is required."));
		}
		mvc.perform(post("/api/auth/session").header("Origin", "http://localhost:5173").contentType(MediaType.APPLICATION_JSON)
				.content("{\"credential\":\"" + "a".repeat(16_385) + "\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error").value("Google credential is too long."));
		verify(auth, never()).signIn(org.mockito.ArgumentMatchers.anyString());
	}

	@Test
	void reportsInvalidGoogleTokenAndHidesInternalFailure() throws Exception {
		when(auth.signIn("bad")).thenThrow(new InvalidGoogleCredentialException());
		when(auth.signIn("unavailable")).thenThrow(new GoogleVerificationUnavailableException("internal details", null));
		mvc.perform(post("/api/auth/session").header("Origin", "http://localhost:5173").contentType(MediaType.APPLICATION_JSON)
				.content("{\"credential\":\"bad\"}"))
				.andExpect(status().isUnauthorized())
				.andExpect(content().json("{\"error\":\"Google ID token is invalid or expired.\"}", true));
		mvc.perform(post("/api/auth/session").header("Origin", "http://localhost:5173").contentType(MediaType.APPLICATION_JSON)
				.content("{\"credential\":\"unavailable\"}"))
				.andExpect(status().isServiceUnavailable())
				.andExpect(content().json("{\"error\":\"Something went wrong. Please try again.\"}", true));
	}

	@Test
	void requiresSessionForRestoreAndSignOut() throws Exception {
		mvc.perform(get("/api/auth/session")).andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("SESSION_REQUIRED"));
		mvc.perform(delete("/api/auth/session").header("Origin", "http://localhost:5173"))
				.andExpect(status().isUnauthorized());
		when(auth.authenticate("valid")).thenReturn(Optional.of(new AthleteSession(UUID.randomUUID(), "subject", "Runner")));
		mvc.perform(delete("/api/auth/session").header("Origin", "http://localhost:5173")
				.cookie(new Cookie("arc_session", "valid")))
				.andExpect(status().isOk()).andExpect(jsonPath("$.signedOut").value(true));
		verify(auth).signOut("valid");
	}

	@Test
	void allowsSignInPreflight() throws Exception {
		mvc.perform(options("/api/auth/session").header("Origin", "http://localhost:5173")
				.header("Access-Control-Request-Method", "POST")
				.header("Access-Control-Request-Headers", "content-type"))
				.andExpect(status().isOk())
				.andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"))
				.andExpect(header().string("Access-Control-Allow-Credentials", "true"));
	}

	@Test
	void rejectsMissingOrUntrustedOriginsBeforeSignInOrSignOut() throws Exception {
		mvc.perform(post("/api/auth/session").contentType(MediaType.APPLICATION_JSON)
				.content("{\"credential\":\"valid\"}"))
				.andExpect(status().isForbidden());
		mvc.perform(delete("/api/auth/session")).andExpect(status().isForbidden());
		mvc.perform(post("/api/auth/session").header("Origin", "https://untrusted.test")
				.contentType(MediaType.APPLICATION_JSON).content("{\"credential\":\"valid\"}"))
				.andExpect(status().isForbidden());
		verify(auth, never()).signIn(org.mockito.ArgumentMatchers.anyString());
		verify(auth, never()).signOut(org.mockito.ArgumentMatchers.anyString());
	}
}
