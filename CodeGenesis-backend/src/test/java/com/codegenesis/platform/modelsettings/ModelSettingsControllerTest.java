package com.codegenesis.platform.modelsettings;

import com.codegenesis.platform.config.RoutingAiModelConfig;
import com.codegenesis.platform.model.entity.User;
import com.codegenesis.platform.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ModelSettingsControllerTest {
    private static final String PATH = "/ai/model-settings";

    @Test void usesAuthenticatedActorAndOnlyReturnsMaskedHint() throws Exception {
        var settings = mock(ModelSettingsService.class);
        var users = mock(UserService.class);
        var user = new User();
        user.setId(42L);
        when(users.getLoginUser(any())).thenReturn(user);
        var controller = new ModelSettingsController(settings, users, mock(RoutingAiModelConfig.class));
        var mvc = MockMvcBuilders.standaloneSetup(controller).build();
        var input = new ModelSettingsService.Input("openai", "demo", "synthetic-local-test-1234");
        var profile = new ModelProfile(input.provider(), input.model(), input.apiKey());
        when(settings.save(42L, input)).thenReturn(profile);
        when(settings.find(42L)).thenReturn(java.util.Optional.of(profile));
        String body = """
                {"userId":99,"provider":"openai","model":"demo","apiKey":"synthetic-local-test-1234"}
                """;
        mvc.perform(put(PATH).header("Access-Token", "live").contentType("application/json").content(body))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.keyHint").value("•••• 1234"))
                .andExpect(content().string(not(containsString(input.apiKey()))));
        mvc.perform(get(PATH).header("Access-Token", "live"))
                .andExpect(jsonPath("$.data.configured").value(true))
                .andExpect(jsonPath("$.data.apiKey").doesNotExist())
                .andExpect(content().string(not(containsString(input.apiKey()))));
        mvc.perform(post(PATH + "/test").header("Access-Token", "live").contentType("application/json").content(body))
                .andExpect(content().string(not(containsString(input.apiKey()))));
        mvc.perform(delete(PATH).header("Access-Token", "live")).andExpect(jsonPath("$.data.configured").value(false));
        mvc.perform(put(PATH).header("Access-Token", "live").contentType("application/json")
                        .content(body.substring(0, body.lastIndexOf('}'))))
                .andExpect(jsonPath("$.code").value(40000))
                .andExpect(content().string(not(containsString(input.apiKey()))));
        verify(settings).save(42L, input);
        verify(settings).find(42L);
        verify(settings).test(42L, input);
        verify(settings).remove(42L);
        verifyNoMoreInteractions(settings);
    }
}
