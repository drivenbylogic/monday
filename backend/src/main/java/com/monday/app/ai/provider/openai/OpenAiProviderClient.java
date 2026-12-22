package com.monday.app.ai.provider.openai;

import com.monday.app.ai.exception.AiException;
import com.monday.app.ai.model.AiProvider;
import com.monday.app.ai.model.AiRequest;
import com.monday.app.ai.model.AiResponse;
import com.monday.app.ai.provider.AiProviderClient;
import com.openai.client.OpenAIClient;
import com.openai.models.ChatCompletion;
import com.openai.models.ChatCompletionCreateParams;
import com.openai.models.ChatCompletionMessageParam;
import com.openai.models.ChatCompletionSystemMessageParam;
import com.openai.models.ChatCompletionUserMessageParam;
import com.openai.models.ResponseFormatJsonObject;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
public class OpenAiProviderClient implements AiProviderClient {

    private final OpenAIClient openAIClient;

    public OpenAiProviderClient(OpenAIClient openAIClient) {
        this.openAIClient = openAIClient;
    }

    @Override
    public AiProvider getProvider() {
        return AiProvider.OPENAI;
    }

    @Override
    public AiResponse generate(AiRequest request) {
        try {
            List<ChatCompletionMessageParam> messages = new ArrayList<>();
            if (request.systemPrompt() != null && !request.systemPrompt().isBlank()) {
                messages.add(ChatCompletionMessageParam.ofSystem(
                        ChatCompletionSystemMessageParam.builder()
                                .content(request.systemPrompt())
                                .build()
                ));
            }
            messages.add(ChatCompletionMessageParam.ofUser(
                    ChatCompletionUserMessageParam.builder()
                            .content(request.prompt())
                            .build()
            ));

            ChatCompletionCreateParams.Builder paramsBuilder = ChatCompletionCreateParams.builder()
                    .model(request.model())
                    .messages(messages);

            if (request.jsonOutput()) {
                paramsBuilder.responseFormat(ResponseFormatJsonObject.builder().build());
            }
            if (request.maxCompletionTokens() != null && request.maxCompletionTokens() > 0) {
                paramsBuilder.maxCompletionTokens(request.maxCompletionTokens().longValue());
            }

            ChatCompletion completion = openAIClient.chat().completions().create(paramsBuilder.build());
            
            var choice = completion.choices().get(0);
            String content = choice.message().content().orElse("");
            if (content.isBlank()) {
                org.slf4j.LoggerFactory.getLogger(OpenAiProviderClient.class)
                        .warn("OpenAI returned blank content: model={}, finishReason={}, usage={}",
                                request.model(), choice.finishReason(), completion.usage().orElse(null));
            }
            return new AiResponse(content);
        } catch (Exception e) {
            throw new AiException("Failed to generate response from OpenAI: " + e.getMessage(), e);
        }
    }
}
