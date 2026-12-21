package com.runningcoach;

import java.util.Optional;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.runningcoach.controller.GarminController;
import com.runningcoach.model.AthleteSession;
import com.runningcoach.repository.GarminRepository;
import com.runningcoach.service.GarminService;
import com.runningcoach.service.SecretEncryptionService;
import com.runningcoach.service.GarminApiClient;
import com.runningcoach.service.CacheService;
import com.runningcoach.interceptor.SessionAuthenticationInterceptor;
import tools.jackson.databind.json.JsonMapper;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GarminStatusTests {
	private GarminRepository repository;
	private MockMvc mvc;

	@BeforeEach
	void setup() {
		repository = mock(GarminRepository.class);
		GarminService service = new GarminService(repository, mock(SecretEncryptionService.class),
				mock(GarminApiClient.class), mock(CacheService.class));
		mvc = MockMvcBuilders.standaloneSetup(new GarminController(service))
				.addInterceptors(new SessionAuthenticationInterceptor(service, new JsonMapper()))
				.build();
	}

	@Test
	void requiresSessionAndClearsCookie() throws Exception {
		mvc.perform(get("/api/garmin/status"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("SESSION_REQUIRED"))
				.andExpect(header().string("Set-Cookie", org.hamcrest.Matchers.containsString("Max-Age=0")));
		verify(repository, never()).findAthleteForSession(anyString());
	}

	@Test
	void rejectsExpiredSession() throws Exception {
		when(repository.findAthleteForSession(anyString())).thenReturn(Optional.empty());
		mvc.perform(get("/api/garmin/status").cookie(new Cookie("arc_session", "expired")))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error").value("Your session has expired. Sign in again."));
	}

	@Test
	void returnsConnectedStatusForHashedSession() throws Exception {
		UUID athleteId = UUID.randomUUID();
		when(repository.findAthleteForSession("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"))
				.thenReturn(Optional.of(new AthleteSession(athleteId, "subject")));
		when(repository.hasConnection(athleteId)).thenReturn(true);

		mvc.perform(get("/api/garmin/status").cookie(new Cookie("arc_session", "abc")))
				.andExpect(status().isOk())
				.andExpect(content().json("{\"connected\":true}", true));
	}

	@Test
	void returnsDisconnectedWhenNoGarminKeyExists() throws Exception {
		UUID athleteId = UUID.randomUUID();
		when(repository.findAthleteForSession(anyString())).thenReturn(Optional.of(new AthleteSession(athleteId, "subject")));
		when(repository.hasConnection(athleteId)).thenReturn(false);

		mvc.perform(get("/api/garmin/status").cookie(new Cookie("arc_session", "abc")))
				.andExpect(status().isOk())
				.andExpect(content().json("{\"connected\":false}", true));
	}

	@Test
	void checksOnlyTheAuthenticatedAthletesConnection() throws Exception {
		UUID connected = UUID.randomUUID();
		UUID disconnected = UUID.randomUUID();
		when(repository.findAthleteForSession("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"))
				.thenReturn(Optional.of(new AthleteSession(connected, "first")));
		when(repository.findAthleteForSession("cb8379ac2098aa165029e3938a51da0bcecfc008fd6795f401178647f96c5b34"))
				.thenReturn(Optional.of(new AthleteSession(disconnected, "second")));
		when(repository.hasConnection(connected)).thenReturn(true);
		when(repository.hasConnection(disconnected)).thenReturn(false);

		mvc.perform(get("/api/garmin/status").cookie(new Cookie("arc_session", "abc")))
				.andExpect(content().json("{\"connected\":true}", true));
		mvc.perform(get("/api/garmin/status").cookie(new Cookie("arc_session", "def")))
				.andExpect(content().json("{\"connected\":false}", true));
	}
}
