package com.vietmate.ai.service;

import com.vietmate.ai.AiTestData;
import com.vietmate.ai.client.GeminiClient;
import com.vietmate.ai.client.GeminiClient.Message;
import com.vietmate.ai.dto.AiItineraryResult;
import com.vietmate.ai.dto.FeasibilityReport;
import com.vietmate.ai.dto.ItineraryRequest;
import com.vietmate.ai.dto.Pace;
import com.vietmate.ai.service.impl.AiItineraryServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AiItineraryServiceImplTest {

    @Mock
    private GeminiClient gemini;
    @Mock
    private FeasibilityChecker checker;

    private AiItineraryServiceImpl service;
    private final ItineraryRequest request = AiTestData.request(1, 2_000_000, Pace.SLOW);
    private final FeasibilityReport report = new FeasibilityReport(100, true, List.of());

    @BeforeEach
    void setUp() {
        service = new AiItineraryServiceImpl(gemini, new PromptService(), new ItineraryDraftParser(), checker);
    }

    @Test
    @DisplayName("A valid first answer is parsed and checked once")
    void validFirstAnswer() {
        when(gemini.generate(anyString(), anyList())).thenReturn(AiTestData.GOOD_JSON);
        when(checker.check(any(), any())).thenReturn(report);

        AiItineraryResult result = service.generate(request);

        assertThat(result.attempts()).isEqualTo(1);
        assertThat(result.draft().days()).hasSize(1);
        assertThat(result.report()).isSameAs(report);
        assertThat(result.rawJson()).isEqualTo(AiTestData.GOOD_JSON);
        verify(gemini, times(1)).generate(anyString(), anyList());
    }

    @Test
    @SuppressWarnings("unchecked")
    @DisplayName("An invalid answer gets one correction message with the problems")
    void correctionAfterInvalidAnswer() {
        when(gemini.generate(anyString(), anyList())).thenReturn("không phải JSON", AiTestData.GOOD_JSON);
        when(checker.check(any(), any())).thenReturn(report);

        AiItineraryResult result = service.generate(request);

        assertThat(result.attempts()).isEqualTo(2);
        ArgumentCaptor<List<Message>> captor = ArgumentCaptor.forClass(List.class);
        verify(gemini, times(2)).generate(anyString(), captor.capture());
        List<Message> second = captor.getAllValues().get(1);
        assertThat(second).hasSize(3);
        assertThat(second.get(1).text()).isEqualTo("không phải JSON");
        assertThat(second.get(2).text()).contains("không đọc được JSON");
    }

    @Test
    @DisplayName("When the corrected answer is still invalid the error is raised and nothing is checked")
    void invalidTwice() {
        when(gemini.generate(anyString(), anyList())).thenReturn("sai", "vẫn sai");

        assertThatThrownBy(() -> service.generate(request)).isInstanceOf(InvalidAiOutputException.class);
        verify(checker, never()).check(any(), any());
    }
}
