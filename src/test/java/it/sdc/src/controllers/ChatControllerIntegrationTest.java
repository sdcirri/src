package it.sdc.src.controllers;

import it.sdc.src.db.entities.ChatDB;
import it.sdc.src.db.entities.MessageDB;
import it.sdc.src.db.entities.UserDB;
import it.sdc.src.db.entities.UserSessionDB;
import it.sdc.src.db.repositories.ChatDBRepository;
import it.sdc.src.db.repositories.MessageDBRepository;
import it.sdc.src.db.repositories.UserDBRepository;
import it.sdc.src.db.repositories.UserSessionDBRepository;
import it.sdc.src.dto.ChatDto;
import it.sdc.src.dto.MessageDto;
import it.sdc.src.dto.requests.MessageRequest;
import it.sdc.src.service.mapping.MessageMapper;
import it.sdc.src.test.BaseIntegrationTest;
import it.sdc.src.test.fixtures.UserFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static it.sdc.src.test.fixtures.BearerAuthFixtures.*;
import static it.sdc.src.test.fixtures.UserFixtures.mockUser;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
public class ChatControllerIntegrationTest extends BaseIntegrationTest {
    private static final Base64.Encoder ENCODER = Base64.getEncoder();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    UserDBRepository userRepository;

    @Autowired
    UserSessionDBRepository sessionRepository;

    @Autowired
    ChatDBRepository chatRepository;

    @Autowired
    MessageDBRepository messageRepository;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    SecureRandom secureRandom;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    MessageMapper messageMapper;

    private void mockMessageHistory(ChatDB chat, int len) {
        List<MessageDB> messages = new ArrayList<>();
        for (int i = 0; i < len; i++) {
            byte[] iv = new byte[16], data = new byte[128];
            secureRandom.nextBytes(iv);
            secureRandom.nextBytes(data);

            messages.add(messageRepository.save(
                    MessageDB.builder()
                            .iv(iv)
                            .data(data)
                            .sender(i % 2 == 0 ? chat.getUser1() : chat.getUser2())
                            .timestamp(Instant.now().truncatedTo(ChronoUnit.MILLIS))
                            .chat(chat)
                            .build()
            ));
        }

    }

    private List<MessageDB> mockMessageHistoryWithDistinctTimestamps(ChatDB chat, int len) {
        List<MessageDB> messages = new ArrayList<>();
        for (int i = 0; i < len; i++) {
            byte[] iv = new byte[16], data = new byte[128];
            secureRandom.nextBytes(iv);
            secureRandom.nextBytes(data);

            messages.add(messageRepository.save(
                    MessageDB.builder()
                            .iv(iv)
                            .data(data)
                            .sender(i % 2 == 0 ? chat.getUser1() : chat.getUser2())
                            .timestamp(Instant.EPOCH.plus(i, ChronoUnit.SECONDS))
                            .chat(chat)
                            .build()
            ));
        }

        return messages;
    }

    private static ChatDB mockChat(UserDB user1, UserDB user2) {
        // Ensures user order (`.toString()` enforces SQL ordering)
        return ChatDB.builder()
                .user1(user1.getId().toString().compareTo(user2.getId().toString()) < 0 ? user1 : user2)
                .user2(user1.getId().toString().compareTo(user2.getId().toString()) < 0 ? user2 : user1)
                .build();
    }

    private static MessageRequest mockMessageRequest() {
        byte[] iv = new byte[12];
        Arrays.fill(iv, (byte) 1);

        return new MessageRequest(
                ENCODER.encodeToString(iv),
                ENCODER.encodeToString("Hello there!".getBytes())
        );
    }

    static Stream<MessageRequest> badMessageRequests() {
        String goodIV = ENCODER.encodeToString(new byte[] {1, 2}), goodData = ENCODER.encodeToString(new byte[] {3, 4, 5, 6, 7, 8});
        return Stream.of(
                null,
                new MessageRequest(goodData, null),
                new MessageRequest(goodData, ""),
                new MessageRequest(goodData, "definitely not Base64"),
                new MessageRequest(null, goodIV),
                new MessageRequest("", goodIV),
                new MessageRequest("definitely not Base64", goodIV)
        );
    }

    @BeforeEach
    void setUp() {
        UserFixtures.resetUserCounter();
    }

    @Test
    void getMyChats_shouldListCurrentUserChats() throws Exception {
        UserDB user = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB session = sessionRepository.save(mockSession(user));
        List<ChatDto> expectedChats = new ArrayList<>();

        for (int i = 2; i < 12; i++) {
            UserDB contact = userRepository.save(mockUser(passwordEncoder));
            ChatDB chat = chatRepository.save(mockChat(user, contact));
            MessageDB message = mockMessageHistoryWithDistinctTimestamps(chat, 5).getLast();
            chat = chatRepository.findById(chat.getId()).orElseThrow();
            long unreadCount = chat.getUser1().getId().equals(user.getId()) ? 2L : 3L;
            expectedChats.add(new ChatDto(
                    chat.getId(),
                    contact.getId(),
                    messageMapper.toDto(message, user.getId()),
                    unreadCount
            ));
        }

        MvcResult result = mockMvc.perform(
                get("/chats")
                        .cookie(mockAccessCookie(session))
                        .accept(MediaType.APPLICATION_JSON)
        ).andExpect(status().isOk()).andReturn();

        List<ChatDto> userChats = objectMapper.readValue(
                result.getResponse().getContentAsString(),
                new TypeReference<>() {}
        );

        assertThat(userChats).containsExactlyInAnyOrderElementsOf(expectedChats);

        assertThat(userChats.stream()
                .map(chat -> chat.lastMessage().timestamp())
                .toList())
                .isSortedAccordingTo(Comparator.reverseOrder());
    }

    @Test
    void getMyChats_requiresAuth() throws Exception {
        mockMvc.perform(
                get("/chats").accept(MediaType.APPLICATION_JSON)
        ).andExpect(status().isUnauthorized());
    }

    @Test
    void getMessageHistory_shouldReturnChatHistory() throws Exception {
        UserDB user1 = userRepository.save(mockUser(passwordEncoder));
        UserDB user2 = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB session = sessionRepository.save(mockSession(user1));
        ChatDB chat = chatRepository.save(mockChat(user1, user2));
        List<MessageDto> expected = mockMessageHistoryWithDistinctTimestamps(chat, 10).stream()
                .sorted(Comparator.comparing(MessageDB::getTimestamp).reversed())
                .map(msg -> messageMapper.toDto(msg, user1.getId()))
                .toList();

        MvcResult result = mockMvc.perform(
                get("/chats/{contactId}", user2.getId())
                        .param("n", "20")
                        .cookie(mockAccessCookie(session))
                        .accept(MediaType.APPLICATION_JSON)
        ).andExpect(status().isOk()).andReturn();

        List<MessageDto> history = objectMapper.readValue(
                result.getResponse().getContentAsString(),
                new TypeReference<>() {}
        );

        assertThat(history).isEqualTo(expected);
    }

    @Test
    void getMessageHistory_shouldPaginateResults() throws Exception {
        UserDB user1 = userRepository.save(mockUser(passwordEncoder));
        UserDB user2 = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB session = sessionRepository.save(mockSession(user1));
        ChatDB chat = chatRepository.save(mockChat(user1, user2));
        List<MessageDB> messages = mockMessageHistoryWithDistinctTimestamps(chat, 25);
        List<MessageDto> newestFirst = messages.stream()
                .sorted(Comparator.comparing(MessageDB::getTimestamp).reversed())
                .map(msg -> messageMapper.toDto(msg, user1.getId()))
                .toList();

        MvcResult firstPage = mockMvc.perform(
                get("/chats/{contactId}", user2.getId())
                        .param("n", "10")
                        .cookie(mockAccessCookie(session))
                        .accept(MediaType.APPLICATION_JSON)
        ).andExpect(status().isOk()).andReturn();
        List<MessageDto> page0 = objectMapper.readValue(
                firstPage.getResponse().getContentAsString(),
                new TypeReference<>() {}
        );

        MvcResult secondPage = mockMvc.perform(
                get("/chats/{contactId}", user2.getId())
                        .param("n", "10")
                        .param("before", page0.getLast().id().toString())
                        .cookie(mockAccessCookie(session))
                        .accept(MediaType.APPLICATION_JSON)
        ).andExpect(status().isOk()).andReturn();
        List<MessageDto> page1 = objectMapper.readValue(
                secondPage.getResponse().getContentAsString(),
                new TypeReference<>() {}
        );

        MvcResult thirdPage = mockMvc.perform(
                get("/chats/{contactId}", user2.getId())
                        .param("n", "10")
                        .param("before", page1.getLast().id().toString())
                        .cookie(mockAccessCookie(session))
                        .accept(MediaType.APPLICATION_JSON)
        ).andExpect(status().isOk()).andReturn();
        List<MessageDto> page2 = objectMapper.readValue(
                thirdPage.getResponse().getContentAsString(),
                new TypeReference<>() {}
        );

        assertThat(page0).hasSize(10).isEqualTo(newestFirst.subList(0, 10));
        assertThat(page1).hasSize(10).isEqualTo(newestFirst.subList(10, 20));
        assertThat(page2).hasSize(5).isEqualTo(newestFirst.subList(20, 25));
    }

    @Test
    void getMessageHistory_shouldRejectInvalidPaginationParams() throws Exception {
        UserDB user1 = userRepository.save(mockUser(passwordEncoder));
        UserDB user2 = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB session = sessionRepository.save(mockSession(user1));
        chatRepository.save(mockChat(user1, user2));

        mockMvc.perform(
                get("/chats/{contactId}", user2.getId())
                        .param("n", "0")
                        .cookie(mockAccessCookie(session))
                        .accept(MediaType.APPLICATION_JSON)
        ).andExpect(status().isBadRequest());

        mockMvc.perform(
                get("/chats/{contactId}", user2.getId())
                        .param("n", "10")
                        .param("before", "bad uuid")
                        .cookie(mockAccessCookie(session))
                        .accept(MediaType.APPLICATION_JSON)
        ).andExpect(status().isBadRequest());
    }

    @Test
    void getMessageHistory_requiresAuth() throws Exception {
        mockMvc.perform(
                get("/chats/{contactId}", UUID.randomUUID()).accept(MediaType.APPLICATION_JSON)
        ).andExpect(status().isUnauthorized());
    }

    @Test
    void getMessageHistory_shouldErrorOnNonexistentChat() throws Exception {
        UserDB user = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB session = sessionRepository.save(mockSession(user));

        mockMvc.perform(
                get("/chats/{contactId}", UUID.randomUUID())
                        .param("n", "10")
                        .cookie(mockAccessCookie(session))
                        .accept(MediaType.APPLICATION_JSON)
        ).andExpect(status().isNotFound());
    }

    @Test
    void sendMessage_shouldSendMessage() throws Exception {
        UserDB user = userRepository.save(mockUser(passwordEncoder));
        UserDB contact = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB session = sessionRepository.save(mockSession(user));
        ChatDB chat = chatRepository.save(mockChat(user, contact));
        mockMessageHistory(chat, 1);

        MessageRequest request = mockMessageRequest();

        MvcResult result = mockMvc.perform(
                post("/chats/{contactId}", contact.getId())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .cookie(mockAccessCookie(session))
                        .content(objectMapper.writeValueAsString(request))
        ).andExpect(status().isCreated()).andReturn();

        MessageDto sent = objectMapper.readValue(result.getResponse().getContentAsString(), MessageDto.class);
        assertThat(sent.iv()).isEqualTo(request.messageIV());
        assertThat(sent.data()).isEqualTo(request.messageData());
        assertThat(sent.direction()).isEqualTo(MessageDto.MessageDirection.OUTGOING);
    }

    @Test
    void sendMessage_sentMessageShouldStartUnread() throws Exception {
        UserDB user = userRepository.save(mockUser(passwordEncoder));
        UserDB contact = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB session = sessionRepository.save(mockSession(user));
        ChatDB chat = chatRepository.save(mockChat(user, contact));
        mockMessageHistory(chat, 1);

        MessageRequest request = mockMessageRequest();

        MvcResult result = mockMvc.perform(
                post("/chats/{contactId}", contact.getId())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .cookie(mockAccessCookie(session))
                        .content(objectMapper.writeValueAsString(request))
        ).andExpect(status().isCreated()).andReturn();

        MessageDto sent = objectMapper.readValue(result.getResponse().getContentAsString(), MessageDto.class);
        UUID messageId = sent.id();

        MessageDB persisted = messageRepository.findById(messageId).orElseThrow(
                () -> new Exception("Message with ID " + messageId + " not found, that's very very bad ...")
        );
        assertThat(persisted.isRead()).isFalse();
    }

    @Test
    void sendMessage_shouldCreateChatIfNotExists() throws Exception {
        UserDB user = userRepository.save(mockUser(passwordEncoder));
        UserDB contact = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB session = sessionRepository.save(mockSession(user));

        MessageRequest request = mockMessageRequest();

        mockMvc.perform(
                post("/chats/{contactId}", contact.getId())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .cookie(mockAccessCookie(session))
                        .content(objectMapper.writeValueAsString(request))
        ).andExpect(status().isCreated());

        List<ChatDB> chats = chatRepository.findByUserId(user.getId());
        assertThat(chats).hasSize(1);
        ChatDB chat = chats.getFirst();

        assertThat(
                messageRepository.findByChatIdOrderByTimestampDescIdDesc(chat.getId(), Pageable.ofSize(10))
        ).hasSize(1);
    }

    @Test
    void sendMessage_requiresAuth() throws Exception {
        mockMvc.perform(
                post("/chats/{contactId}", UUID.randomUUID())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(mockMessageRequest()))
        ).andExpect(status().isUnauthorized());
    }

    @Test
    void sendMessage_shouldErrorOnNonexistentUser() throws Exception {
        UserDB user = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB session = sessionRepository.save(mockSession(user));

        mockMvc.perform(
                post("/chats/{contactId}", UUID.randomUUID())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .cookie(mockAccessCookie(session))
                        .content(objectMapper.writeValueAsString(mockMessageRequest()))
        ).andExpect(status().isNotFound());
    }

    @Test
    void sendMessage_noRaceConditionOnChatInitialization() throws Exception {
        UserDB user1 = userRepository.save(mockUser(passwordEncoder)), user2 = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB session1 = sessionRepository.save(mockSession(user1)), session2 = sessionRepository.save(mockSession(user2));

        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<Boolean> future1 = executor.submit(() -> {
                try {
                    mockMvc.perform(
                            post("/chats/{contactId}", user2.getId())
                                    .with(csrf())
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .cookie(mockAccessCookie(session1))
                                    .content(objectMapper.writeValueAsString(mockMessageRequest()))
                    ).andExpect(status().isCreated());
                    return true;
                } catch (Exception e) {
                    return false;
                }
            });
            Future<Boolean> future2 = executor.submit(() -> {
                try {
                    mockMvc.perform(
                            post("/chats/{contactId}", user1.getId())
                                    .with(csrf())
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .cookie(mockAccessCookie(session2))
                                    .content(objectMapper.writeValueAsString(mockMessageRequest()))
                    ).andExpect(status().isCreated());
                    return true;
                } catch (Exception e) {
                    return false;
                }
            });
            assertTrue(future1.get(10, TimeUnit.SECONDS) && future2.get(10, TimeUnit.SECONDS));
        }
    }

    @ParameterizedTest
    @MethodSource("badMessageRequests")
    void sendMessage_shouldRejectInvalidMessageBodies(MessageRequest badRequest) throws Exception {
        UserDB user = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB session = sessionRepository.save(mockSession(user));

        mockMvc.perform(
                post("/chats/{contactId}", UUID.randomUUID())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .cookie(mockAccessCookie(session))
                        .content(objectMapper.writeValueAsString(badRequest))
        ).andExpect(status().isBadRequest());
    }

    @Test
    void readMessages_shouldReadMessages() throws Exception {
        UserDB user = userRepository.save(mockUser(passwordEncoder));
        UserDB contact = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB session = sessionRepository.save(mockSession(user));
        ChatDB chat = chatRepository.save(mockChat(user, contact));
        byte[] iv = new byte[16], data = new byte[128];
        secureRandom.nextBytes(iv);
        secureRandom.nextBytes(data);

        MessageDB message1ToRead = messageRepository.save(
                MessageDB.builder()
                        .iv(iv)
                        .data(data)
                        .sender(contact)
                        .timestamp(Instant.now().truncatedTo(ChronoUnit.MILLIS))
                        .chat(chat)
                        .build()
        );
        MessageDB message2ToRead = messageRepository.save(
                MessageDB.builder()
                        .iv(iv)
                        .data(data)
                        .sender(contact)
                        .timestamp(Instant.now().truncatedTo(ChronoUnit.MILLIS))
                        .chat(chat)
                        .build()
        );

        mockMvc.perform(
                post("/chats/{contactId}/read?until={messageId}", contact.getId(), message1ToRead.getId())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .cookie(mockAccessCookie(session))
        ).andExpect(status().isNoContent());

        message1ToRead = messageRepository.findById(message1ToRead.getId()).get();
        assertThat(message1ToRead.isRead()).isTrue();
        message2ToRead = messageRepository.findById(message2ToRead.getId()).get();
        assertThat(message2ToRead.isRead()).isTrue();
    }

    @Test
    void readMessages_shouldRespectBoundary() throws Exception {
        UserDB user = userRepository.save(mockUser(passwordEncoder));
        UserDB contact = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB session = sessionRepository.save(mockSession(user));
        ChatDB chat = chatRepository.save(mockChat(user, contact));
        byte[] iv = new byte[16], data = new byte[128];
        secureRandom.nextBytes(iv);
        secureRandom.nextBytes(data);

        MessageDB messageNotToRead = messageRepository.save(
                MessageDB.builder()
                        .iv(iv)
                        .data(data)
                        .sender(contact)
                        .timestamp(Instant.now().truncatedTo(ChronoUnit.MILLIS))
                        .chat(chat)
                        .build()
        );
        MessageDB message1ToRead = messageRepository.save(
                MessageDB.builder()
                        .iv(iv)
                        .data(data)
                        .sender(contact)
                        .timestamp(Instant.now().truncatedTo(ChronoUnit.MILLIS))
                        .chat(chat)
                        .build()
        );
        MessageDB message2ToRead = messageRepository.save(
                MessageDB.builder()
                        .iv(iv)
                        .data(data)
                        .sender(contact)
                        .timestamp(Instant.now().truncatedTo(ChronoUnit.MILLIS))
                        .chat(chat)
                        .build()
        );

        mockMvc.perform(
                post("/chats/{contactId}/read?until={messageId}", contact.getId(), message1ToRead.getId())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .cookie(mockAccessCookie(session))
        ).andExpect(status().isNoContent());

        messageNotToRead = messageRepository.findById(messageNotToRead.getId()).get();
        assertThat(messageNotToRead.isRead()).isFalse();
        message1ToRead = messageRepository.findById(message1ToRead.getId()).get();
        assertThat(message1ToRead.isRead()).isTrue();
        message2ToRead = messageRepository.findById(message2ToRead.getId()).get();
        assertThat(message2ToRead.isRead()).isTrue();
    }

    @Test
    void readMessages_shouldIgnoreSelfMessages() throws Exception {
        UserDB user = userRepository.save(mockUser(passwordEncoder));
        UserDB contact = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB session = sessionRepository.save(mockSession(user));
        ChatDB chat = chatRepository.save(mockChat(user, contact));
        byte[] iv = new byte[16], data = new byte[128];
        secureRandom.nextBytes(iv);
        secureRandom.nextBytes(data);

        MessageDB message1ToRead = messageRepository.save(
                MessageDB.builder()
                        .iv(iv)
                        .data(data)
                        .sender(contact)
                        .timestamp(Instant.now().truncatedTo(ChronoUnit.MILLIS))
                        .chat(chat)
                        .build()
        );
        MessageDB messageNotToRead = messageRepository.save(
                MessageDB.builder()
                        .iv(iv)
                        .data(data)
                        .sender(user)
                        .timestamp(Instant.now().truncatedTo(ChronoUnit.MILLIS))
                        .chat(chat)
                        .build()
        );
        MessageDB message2ToRead = messageRepository.save(
                MessageDB.builder()
                        .iv(iv)
                        .data(data)
                        .sender(contact)
                        .timestamp(Instant.now().truncatedTo(ChronoUnit.MILLIS))
                        .chat(chat)
                        .build()
        );

        mockMvc.perform(
                post("/chats/{contactId}/read?until={messageId}", contact.getId(), message1ToRead.getId())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .cookie(mockAccessCookie(session))
        ).andExpect(status().isNoContent());

        messageNotToRead = messageRepository.findById(messageNotToRead.getId()).get();
        assertThat(messageNotToRead.isRead()).isFalse();
        message1ToRead = messageRepository.findById(message1ToRead.getId()).get();
        assertThat(message1ToRead.isRead()).isTrue();
        message2ToRead = messageRepository.findById(message2ToRead.getId()).get();
        assertThat(message2ToRead.isRead()).isTrue();
    }

    @Test
    void readMessage_shouldErrorOnNonexistentChat() throws Exception {
        UserDB user = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB session = sessionRepository.save(mockSession(user));

        mockMvc.perform(
                post("/chats/{contactId}/messages/{messageId}/read", UUID.randomUUID(), UUID.randomUUID())
                        .with(csrf())
                        .cookie(mockAccessCookie(session))
        ).andExpect(status().isNotFound());
    }

    @Test
    void readMessage_shouldErrorOnNonexistentMessage() throws Exception {
        UserDB user = userRepository.save(mockUser(passwordEncoder));
        UserDB contact = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB session = sessionRepository.save(mockSession(user));
        chatRepository.save(mockChat(user, contact));

        mockMvc.perform(
                post("/chats/{contactId}/messages/{messageId}/read", contact.getId(), UUID.randomUUID())
                        .with(csrf())
                        .cookie(mockAccessCookie(session))
        ).andExpect(status().isNotFound());
    }
}
