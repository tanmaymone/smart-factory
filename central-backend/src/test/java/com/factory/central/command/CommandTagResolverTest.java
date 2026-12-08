package com.factory.central.command;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.factory.central.registry.Protocol;
import com.factory.central.registry.TagDataType;
import com.factory.central.registry.TagMapping;
import com.factory.central.registry.TagMappingRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.NullNode;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

@Tag("RCA-SF-CMD-IDENTIFIER")
class CommandTagResolverTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private final TagMappingRepository repository = mock(TagMappingRepository.class);
    private final CommandTagResolver resolver = new CommandTagResolver(repository);

    @Test
    void rejectsWhenBothTagIdAndTagCodeProvided() {
        UUID tagId = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
        CommandRequest request = new CommandRequest(
                "INDORE",
                "LINE-01",
                tagId,
                "GYP_FEED_SP_KGH",
                NullNode.getInstance(),
                null,
                "reason",
                null,
                null,
                null);

        assertThatThrownBy(() -> resolver.resolve(request))
                .isInstanceOf(CommandException.class)
                .satisfies(ex -> {
                    CommandException command = (CommandException) ex;
                    assertThat(command.getCode()).isEqualTo(CommandErrorCode.VALIDATION_FAILED);
                    assertThat(command.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                });
    }

    @Test
    void rejectsWhenNeitherTagIdNorTagCodeProvided() {
        CommandRequest request = new CommandRequest(
                "INDORE", "LINE-01", null, null, NullNode.getInstance(), null, "reason", null, null, null);

        assertThatThrownBy(() -> resolver.resolve(request))
                .isInstanceOf(CommandException.class)
                .extracting(ex -> ((CommandException) ex).getCode())
                .isEqualTo(CommandErrorCode.VALIDATION_FAILED);
    }

    @Test
    void resolvesByTagIdWhenTagCodeAbsent() {
        UUID tagId = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
        TagMapping tag = sampleTag(tagId, "GYP_FEED_SP_KGH");
        when(repository.findById(tagId)).thenReturn(Optional.of(tag));

        CommandRequest request = new CommandRequest(
                "INDORE", "LINE-01", tagId, null, MAPPER.getNodeFactory().numberNode(1.0), null, "reason");

        assertThat(resolver.resolve(request)).isSameAs(tag);
    }

    @Test
    void resolvesByTagCodeWhenTagIdAbsent() {
        TagMapping tag = sampleTag(UUID.randomUUID(), "VALVE_101_POS");
        when(repository.findBySiteIdAndLineIdAndTagCode("INDORE", "LINE-01", "VALVE_101_POS"))
                .thenReturn(Optional.of(tag));

        CommandRequest request = new CommandRequest(
                "INDORE",
                "LINE-01",
                null,
                "VALVE_101_POS",
                MAPPER.getNodeFactory().numberNode(55.0),
                null,
                "reason");

        assertThat(resolver.resolve(request)).isSameAs(tag);
    }

    private static TagMapping sampleTag(UUID id, String tagCode) {
        return new TagMapping(
                id,
                "INDORE",
                "LINE-01",
                tagCode,
                "test tag",
                Protocol.OPC_UA,
                "opc.tcp://localhost",
                "nsu=http://example/;i=1",
                TagDataType.FLOAT,
                "unit",
                true,
                0.0,
                100.0,
                0.5,
                null,
                null,
                null,
                null,
                null);
    }
}