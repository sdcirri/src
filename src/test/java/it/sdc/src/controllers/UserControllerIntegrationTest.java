package it.sdc.src.controllers;

import it.sdc.src.db.entities.UserCryptoDB;
import it.sdc.src.db.entities.UserDB;
import it.sdc.src.db.entities.UserSessionDB;
import it.sdc.src.db.repositories.UserCryptoDBRepository;
import it.sdc.src.db.repositories.UserDBRepository;
import it.sdc.src.db.repositories.UserSessionDBRepository;
import it.sdc.src.dto.ContactCryptoDto;
import it.sdc.src.dto.UserCryptoDto;
import it.sdc.src.dto.UserDto;
import it.sdc.src.dto.requests.accountedits.DisplayNameChangeRequest;
import it.sdc.src.dto.requests.accountedits.UsernameChangeRequest;
import it.sdc.src.service.ObjectStorageService;
import it.sdc.src.service.ProPicNormalizer;
import it.sdc.src.service.mapping.UserCryptoMapper;
import it.sdc.src.service.mapping.UserMapper;
import it.sdc.src.test.BaseIntegrationTest;
import it.sdc.src.test.fixtures.UserFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.awt.*;
import java.util.*;
import java.util.List;

import static it.sdc.src.test.fixtures.BearerAuthFixtures.mockAccessCookie;
import static it.sdc.src.test.fixtures.BearerAuthFixtures.mockSession;
import static it.sdc.src.test.fixtures.CryptoFixtures.mockUserCryptoDBSpecs;
import static it.sdc.src.test.fixtures.GraphicsFixtures.createPngImage;
import static it.sdc.src.test.fixtures.UserFixtures.mockUser;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
public class UserControllerIntegrationTest extends BaseIntegrationTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    UserDBRepository userRepository;

    @Autowired
    UserSessionDBRepository sessionRepository;

    @Autowired
    UserCryptoDBRepository cryptoRepository;

    @Autowired
    UserMapper userMapper;

    @Autowired
    UserCryptoMapper cryptoMapper;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    ObjectStorageService objectStorageService;

    @Autowired
    ProPicNormalizer proPicNormalizer;

    @BeforeEach
    void setUp() {
        UserFixtures.resetUserCounter();
    }

    @Test
    void searchUsers_matchesUsernames() throws Exception {
        UserDB myUser = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB mySession = sessionRepository.save(mockSession(myUser));

        for (int i = 2; i <= 6; i++)
            userRepository.save(mockUser(passwordEncoder));

        String goodPrefix = "user", badPrefix = "test";     // all mock users start with "user"

        MvcResult result = mockMvc.perform(
                get("/users/search?q=" + goodPrefix)
                        .cookie(mockAccessCookie(mySession))
        ).andExpect(status().isOk()).andReturn();

        List<UserDto> results = objectMapper.readValue(
                result.getResponse().getContentAsString(),
                new TypeReference<>() {}
        );

        assertThat(results).hasSize(5);             // current user should be excluded

        result = mockMvc.perform(
                get("/users/search?q=" + badPrefix)
                        .cookie(mockAccessCookie(mySession))
        ).andExpect(status().isOk()).andReturn();

        results = objectMapper.readValue(
                result.getResponse().getContentAsString(),
                new TypeReference<>() {}
        );

        assertThat(results).hasSize(0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"user", "User", "USER", "UsER"})
    void searchUsers_shouldBeCaseInsensitive(String query) throws Exception {
        UserDB myUser = userRepository.save(mockUser(passwordEncoder));
        userRepository.save(mockUser(passwordEncoder));
        UserSessionDB mySession = sessionRepository.save(mockSession(myUser));

        MvcResult result = mockMvc.perform(
                get("/users/search?q=" + query)
                        .cookie(mockAccessCookie(mySession))
        ).andExpect(status().isOk()).andReturn();

        List<UserDto> results = objectMapper.readValue(
                result.getResponse().getContentAsString(),
                new TypeReference<>() {}
        );

        assertThat(results).hasSize(1);
    }

    @Test
    void searchUsers_pagesResults() throws Exception {
        UserDB myUser = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB mySession = sessionRepository.save(mockSession(myUser));
        Set<UserDto> expected = new HashSet<>();

        for (int i = 2; i <= 21; i++) {
            UserDB user = userRepository.save(mockUser(passwordEncoder));
            expected.add(userMapper.toDto(user));
        }

        Set<UserDto> merged = new HashSet<>();
        List<UserDto> page;
        int n = 0;
        do {
            MvcResult result = mockMvc.perform(
                    get("/users/search?q=user&n=" + n++)    // all mock users start with "user"
                            .cookie(mockAccessCookie(mySession))
            ).andExpect(status().isOk()).andReturn();

            page = objectMapper.readValue(
                    result.getResponse().getContentAsString(),
                    new TypeReference<>() {}
            );

            assertThat(page).hasSizeLessThanOrEqualTo(10);

            merged.addAll(page);
        } while (!page.isEmpty());

        assertThat(merged).isEqualTo(expected);
    }

    @Test
    void searchUsers_shouldRejectNullQuery() throws Exception {
        UserDB myUser = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB mySession = sessionRepository.save(mockSession(myUser));

        mockMvc.perform(
                get("/users/search")
                        .cookie(mockAccessCookie(mySession))
        ).andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 256, 1024, 2048})
    void searchUsers_querySizeShouldBeBounded(int querySize) throws Exception {
        UserDB myUser = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB mySession = sessionRepository.save(mockSession(myUser));

        mockMvc.perform(
                get("/users/search?q=" + "A".repeat(querySize))
                        .cookie(mockAccessCookie(mySession))
        ).andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(ints = {3, 255})
    void searchUsers_querySizeBoundaryIsInclusive(int querySize) throws Exception {
        UserDB myUser = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB mySession = sessionRepository.save(mockSession(myUser));

        mockMvc.perform(
                get("/users/search?q=" + "A".repeat(querySize))
                        .cookie(mockAccessCookie(mySession))
        ).andExpect(status().isOk());
    }

    @Test
    void searchUsers_requiresAuth() throws Exception {
        mockMvc.perform(
                get("/users/search?q=whatever")
        ).andExpect(status().isUnauthorized());
    }

    @Test
    void getUserInfo_shouldReturnValidInfo() throws Exception {
        UserDB myUser = userRepository.save(mockUser(passwordEncoder));
        UserDB otherUser = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB mySession = sessionRepository.save(mockSession(myUser));

        UserDto expected = userMapper.toDto(otherUser);

        MvcResult result = mockMvc.perform(
                get("/users/" + otherUser.getId())
                        .cookie(mockAccessCookie(mySession))
        ).andExpect(status().isOk()).andReturn();

        UserDto userInfo = objectMapper.readValue(result.getResponse().getContentAsString(), UserDto.class);
        assertThat(userInfo).isEqualTo(expected);
    }

    @Test
    void getUserInfo_shouldReturnOwnInfo() throws Exception {
        UserDB myUser = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB mySession = sessionRepository.save(mockSession(myUser));

        UserDto expected = userMapper.toDto(myUser);

        MvcResult result = mockMvc.perform(
                get("/users/" + myUser.getId())
                        .cookie(mockAccessCookie(mySession))
        ).andExpect(status().isOk()).andReturn();

        UserDto userInfo = objectMapper.readValue(result.getResponse().getContentAsString(), UserDto.class);
        assertThat(userInfo).isEqualTo(expected);
    }

    @Test
    void getUserInfo_shouldErrorOnNonexistingUserId() throws Exception {
        UserDB myUser = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB mySession = sessionRepository.save(mockSession(myUser));
        UUID badUserId;
        do {
            badUserId = UUID.randomUUID();
        } while (badUserId.equals(myUser.getId()));

        mockMvc.perform(
                get("/users/" + badUserId)
                        .cookie(mockAccessCookie(mySession))
        ).andExpect(status().isNotFound());
    }

    @Test
    void getUserInfo_requiresAuth() throws Exception {
        mockMvc.perform(
                get("/users/" + UUID.randomUUID())
        ).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"aaaa", "123", "null"})
    void getUserInfo_shouldOnlyAcceptValidUUIDs(String badId) throws Exception {
        UserDB myUser = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB mySession = sessionRepository.save(mockSession(myUser));

        mockMvc.perform(
                get("/users/" + badId)
                        .cookie(mockAccessCookie(mySession))
        ).andExpect(status().isBadRequest());
    }

    @Test
    void setDisplayName_shouldChangeOwnDisplayName() throws Exception {
        UserDB myUser = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB mySession = sessionRepository.save(mockSession(myUser));

        DisplayNameChangeRequest request = new DisplayNameChangeRequest("Cool display name");
        UserDto expected = new UserDto(
                myUser.getId(),
                myUser.getUsername(),
                request.displayName()
        );

        MvcResult result = mockMvc.perform(
                put("/users/me/display_name")
                        .with(csrf())
                        .cookie(mockAccessCookie(mySession))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
        ).andExpect(status().isOk()).andReturn();

        UserDto newInfo = objectMapper.readValue(result.getResponse().getContentAsString(), UserDto.class);
        assertThat(newInfo).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 256, 1024})
    void setDisplayName_shouldRejectDisplayNameWithBadLength(int length) throws Exception {
        UserDB myUser = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB mySession = sessionRepository.save(mockSession(myUser));

        DisplayNameChangeRequest request = new DisplayNameChangeRequest("A".repeat(length));

        mockMvc.perform(
                put("/users/me/display_name")
                        .with(csrf())
                        .cookie(mockAccessCookie(mySession))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
        ).andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 255 })
    void setDisplayName_displayNameBoundaryIsInclusive(int length) throws Exception {
        UserDB myUser = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB mySession = sessionRepository.save(mockSession(myUser));

        String displayName = "A".repeat(length);
        DisplayNameChangeRequest request = new DisplayNameChangeRequest(displayName);

        MvcResult result = mockMvc.perform(
                put("/users/me/display_name")
                        .with(csrf())
                        .cookie(mockAccessCookie(mySession))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
        ).andExpect(status().isOk()).andReturn();

        UserDto newInfo = objectMapper.readValue(result.getResponse().getContentAsString(), UserDto.class);
        assertThat(newInfo.displayName()).isEqualTo(request.displayName());
    }

    @Test
    void setDisplayName_requiresAuth() throws Exception {
        mockMvc.perform(
                get("/users/me/display_name")
        ).andExpect(status().isUnauthorized());
    }

    @Test
    void setUsername_shouldChangeOwnUsername() throws Exception {
        UserDB myUser = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB mySession = sessionRepository.save(mockSession(myUser));

        UsernameChangeRequest request = new UsernameChangeRequest("cool_username_2");
        UserDto expected = new UserDto(
                myUser.getId(),
                request.username(),
                myUser.getDisplayName()
        );

        MvcResult result = mockMvc.perform(
                put("/users/me/username")
                        .with(csrf())
                        .cookie(mockAccessCookie(mySession))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
        ).andExpect(status().isOk()).andReturn();

        UserDto newInfo = objectMapper.readValue(result.getResponse().getContentAsString(), UserDto.class);
        assertThat(newInfo).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 256, 1024})
    void setUsername_shouldRejectUsernameWithBadLength(int length) throws Exception {
        UserDB myUser = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB mySession = sessionRepository.save(mockSession(myUser));

        UsernameChangeRequest request = new UsernameChangeRequest("A".repeat(length));

        mockMvc.perform(
                put("/users/me/username")
                        .with(csrf())
                        .cookie(mockAccessCookie(mySession))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
        ).andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(ints = { 3, 255 })
    void setUsername_usernameBoundaryIsInclusive(int length) throws Exception {
        UserDB myUser = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB mySession = sessionRepository.save(mockSession(myUser));

        String username = "A".repeat(length);
        UsernameChangeRequest request = new UsernameChangeRequest(username);

        MvcResult result = mockMvc.perform(
                put("/users/me/username")
                        .with(csrf())
                        .cookie(mockAccessCookie(mySession))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
        ).andExpect(status().isOk()).andReturn();

        UserDto newInfo = objectMapper.readValue(result.getResponse().getContentAsString(), UserDto.class);
        assertThat(newInfo.username()).isEqualTo(request.username());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "a weird username",
            "no$pec1@lCh@rs@ll0w3d!!!1!"
    })
    void setUsername_shouldRejectBadUsernames(String username) throws Exception {
        UserDB myUser = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB mySession = sessionRepository.save(mockSession(myUser));

        mockMvc.perform(
                put("/users/me/username")
                        .with(csrf())
                        .cookie(mockAccessCookie(mySession))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UsernameChangeRequest(username)))
        ).andExpect(status().isBadRequest());
    }

    @Test
    void setUsername_requiresAuth() throws Exception {
        mockMvc.perform(
                get("/users/me/username")
        ).andExpect(status().isUnauthorized());
    }

    @Test
    void getProPic_shouldGetUserProPic() throws Exception {
        UserDB myUser = mockUser(passwordEncoder);
        myUser = userRepository.save(myUser);
        UserSessionDB mySession = sessionRepository.save(mockSession(myUser));

        byte[] proPicToSet = proPicNormalizer.normalizeImage(createPngImage(256, 256, Color.GREEN));
        objectStorageService.putProPic(myUser.getId(), proPicToSet);

        MvcResult result = mockMvc.perform(
                get("/users/{userId}/propic", myUser.getId())
                        .with(csrf())
                        .cookie(mockAccessCookie(mySession))
        ).andExpect(status().isOk()).andReturn();
        byte[] proPic = result.getResponse().getContentAsByteArray();

        assertThat(proPic).containsExactly(proPicToSet);
    }

    @Test
    void getProPic_shouldGetOtherUserProPic() throws Exception {
        UserDB myUser = mockUser(passwordEncoder), otherUser = mockUser(passwordEncoder);
        myUser = userRepository.save(myUser);
        otherUser = userRepository.save(otherUser);
        UserSessionDB mySession = sessionRepository.save(mockSession(myUser));

        byte[] proPicToSet = proPicNormalizer.normalizeImage(createPngImage(256, 256, Color.GREEN));
        objectStorageService.putProPic(otherUser.getId(), proPicToSet);

        MvcResult result = mockMvc.perform(
                get("/users/{userId}/propic", otherUser.getId())
                        .with(csrf())
                        .cookie(mockAccessCookie(mySession))
        ).andExpect(status().isOk()).andReturn();
        byte[] proPic = result.getResponse().getContentAsByteArray();

        assertThat(proPic).containsExactly(proPicToSet);
    }

    @Test
    void getProPic_shouldErrorOnNonexistingUserId() throws Exception {
        UserDB myUser = mockUser(passwordEncoder);
        myUser = userRepository.save(myUser);
        UserSessionDB mySession = sessionRepository.save(mockSession(myUser));
        UUID badUserId = UUID.randomUUID();
        while (badUserId.equals(myUser.getId())) badUserId = UUID.randomUUID();

        mockMvc.perform(
                get("/users/{userId}/propic", badUserId)
                        .with(csrf())
                        .cookie(mockAccessCookie(mySession))
        ).andExpect(status().isNotFound());
    }

    @Test
    void setProPic_shouldSetUserProPic() throws Exception {
        UserDB myUser = mockUser(passwordEncoder);
        myUser = userRepository.save(myUser);
        UserSessionDB mySession = sessionRepository.save(mockSession(myUser));

        byte[] proPicToSet = createPngImage(256, 256, Color.GREEN);
        MockMultipartFile mockMultipartFile = new MockMultipartFile(
                "image", "photo.png", "image/png", proPicToSet
        );

        mockMvc.perform(
                multipart(HttpMethod.PUT, "/users/me/propic")
                        .with(csrf())
                        .cookie(mockAccessCookie(mySession))
                        .file(mockMultipartFile)
        ).andExpect(status().isNoContent());

       MvcResult result = mockMvc.perform(
               get("/users/{userId}/propic", myUser.getId())
                       .with(csrf())
                       .cookie(mockAccessCookie(mySession))
       ).andExpect(status().isOk()).andReturn();
       byte[] proPic = result.getResponse().getContentAsByteArray();

       assertThat(proPic).containsExactly(proPicNormalizer.normalizeImage(proPicToSet));
    }

    @Test
    void setProPic_shouldRejectEmptyMultipart() throws Exception {
        UserDB myUser = mockUser(passwordEncoder);
        myUser = userRepository.save(myUser);
        UserSessionDB mySession = sessionRepository.save(mockSession(myUser));

        mockMvc.perform(
                multipart(HttpMethod.PUT, "/users/me/propic")
                        .with(csrf())
                        .cookie(mockAccessCookie(mySession))
        ).andExpect(status().isBadRequest());
    }

    @Test
    void setProPic_shouldRejectBadImage() throws Exception {
        UserDB myUser = mockUser(passwordEncoder);
        myUser = userRepository.save(myUser);
        UserSessionDB mySession = sessionRepository.save(mockSession(myUser));

        byte[] newProPic = new byte[] {1, 2, 3, 4, 5};
        MockMultipartFile mockMultipartFile = new MockMultipartFile(
                "image", "photo.png", "image/png", newProPic
        );

        mockMvc.perform(
                multipart(HttpMethod.PUT, "/users/me/propic")
                        .with(csrf())
                        .cookie(mockAccessCookie(mySession))
                        .file(mockMultipartFile)
        ).andExpect(status().isBadRequest());
    }

    @Test
    void setProPic_requiresAuth() throws Exception {
        MockMultipartFile mockMultipartFile = new MockMultipartFile(
                "image", "photo.png", "image/png", createPngImage(256, 256, Color.GREEN)
        );

        mockMvc.perform(
                multipart(HttpMethod.PUT, "/users/me/propic")
                        .with(csrf())
                        .file(mockMultipartFile)
        ).andExpect(status().isUnauthorized());
    }

    @Test
    void deleteProPic_shouldDeleteUserProPic() throws Exception {
        UserDB myUser = mockUser(passwordEncoder);
        myUser = userRepository.save(myUser);
        UserSessionDB mySession = sessionRepository.save(mockSession(myUser));

        byte[] proPicToSet = proPicNormalizer.normalizeImage(createPngImage(256, 256, Color.GREEN));
        objectStorageService.putProPic(myUser.getId(), proPicToSet);

        mockMvc.perform(
                delete("/users/me/propic")
                        .with(csrf())
                        .cookie(mockAccessCookie(mySession))
        ).andExpect(status().isNoContent());
        MvcResult result = mockMvc.perform(
                get("/users/{userId}/propic", myUser.getId())
                        .with(csrf())
                        .cookie(mockAccessCookie(mySession))
        ).andExpect(status().isOk()).andReturn();
        byte[] proPic = result.getResponse().getContentAsByteArray();

        assertThat(proPic).isEmpty();
    }

    @Test
    void deleteProPic_isIdempotent() throws Exception {
        UserDB myUser = mockUser(passwordEncoder);
        myUser = userRepository.save(myUser);
        UserSessionDB mySession = sessionRepository.save(mockSession(myUser));
        // no profile picture set

        MvcResult result = mockMvc.perform(
                get("/users/{userId}/propic", myUser.getId())
                        .with(csrf())
                        .cookie(mockAccessCookie(mySession))
        ).andExpect(status().isOk()).andReturn();
        byte[] proPic = result.getResponse().getContentAsByteArray();
        assertThat(proPic).isEmpty();

        mockMvc.perform(
                delete("/users/me/propic")
                        .with(csrf())
                        .cookie(mockAccessCookie(mySession))
        ).andExpect(status().isNoContent());
        result = mockMvc.perform(
                get("/users/{userId}/propic", myUser.getId())
                        .with(csrf())
                        .cookie(mockAccessCookie(mySession))
        ).andExpect(status().isOk()).andReturn();
        proPic = result.getResponse().getContentAsByteArray();

        assertThat(proPic).isEmpty();
    }

    @Test
    void deleteProPic_requiresAuth() throws Exception {
        mockMvc.perform(
                delete("/users/me/propic").with(csrf())
        ).andExpect(status().isUnauthorized());
    }

    @Test
    void getCryptoSpecs_shouldReturnOwnCryptoSpecs() throws Exception {
        UserDB myUser = userRepository.save(mockUser(passwordEncoder));
        UserCryptoDB myCrypto = cryptoRepository.save(mockUserCryptoDBSpecs(myUser));
        UserSessionDB mySession = sessionRepository.save(mockSession(myUser));

        UserCryptoDto expected = cryptoMapper.toPrivateDto(myCrypto);

        MvcResult result = mockMvc.perform(
                get("/users/me/crypto")
                        .cookie(mockAccessCookie(mySession))
        ).andExpect(status().isOk()).andReturn();

        UserCryptoDto userCrypto = objectMapper.readValue(result.getResponse().getContentAsString(), UserCryptoDto.class);
        assertThat(userCrypto).isEqualTo(expected);
    }

    @Test
    void getCryptoSpecs_rejectsPartiallyRegisteredUserWith409() throws Exception {
        UserDB myUser = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB mySession = sessionRepository.save(mockSession(myUser));

        mockMvc.perform(
                get("/users/me/crypto")
                        .cookie(mockAccessCookie(mySession))
        ).andExpect(status().isConflict());
    }

    @Test
    void getCryptoSpecs_requiresAuth() throws Exception {
        mockMvc.perform(
                get("/users/me/crypto")
        ).andExpect(status().isUnauthorized());
    }

    @Test
    void getUserCryptoSpecs_shouldReturnUserPublicCryptoSpecs() throws Exception {
        UserDB myUser = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB mySession = sessionRepository.save(mockSession(myUser));

        UserDB contact = userRepository.save(mockUser(passwordEncoder));
        UserCryptoDB contactCrypto = cryptoRepository.save(mockUserCryptoDBSpecs(contact));

        ContactCryptoDto expected = cryptoMapper.toPublicDto(contactCrypto);

        MvcResult result = mockMvc.perform(
                get("/users/{userId}/crypto", contact.getId())
                        .cookie(mockAccessCookie(mySession))
        ).andExpect(status().isOk()).andReturn();

        ContactCryptoDto userCrypto = objectMapper.readValue(result.getResponse().getContentAsString(), ContactCryptoDto.class);
        assertThat(userCrypto).isEqualTo(expected);
    }

    @Test
    void getUserCryptoSpecs_shouldNotLeakPrivateCryptoSpecs() throws Exception {
        UserDB myUser = userRepository.save(mockUser(passwordEncoder));
        UserSessionDB mySession = sessionRepository.save(mockSession(myUser));

        UserDB contact = userRepository.save(mockUser(passwordEncoder));
        cryptoRepository.save(mockUserCryptoDBSpecs(contact));

        MvcResult result = mockMvc.perform(
                get("/users/{userId}/crypto", contact.getId())
                        .cookie(mockAccessCookie(mySession))
        ).andExpect(status().isOk()).andReturn();

        UserCryptoDto userCrypto = objectMapper.readValue(result.getResponse().getContentAsString(), UserCryptoDto.class);
        assertThat(userCrypto.kekSalt()).isNull();
        assertThat(userCrypto.privateEd25519Crypto()).isNull();
        assertThat(userCrypto.privateEd25519IV()).isNull();
        assertThat(userCrypto.privateX25519Crypto()).isNull();
        assertThat(userCrypto.privateX25519IV()).isNull();
    }

    @Test
    void getUserCryptoSpecs_shouldHandleSelf() throws Exception {
        UserDB myUser = userRepository.save(mockUser(passwordEncoder));
        UserCryptoDB myCrypto = cryptoRepository.save(mockUserCryptoDBSpecs(myUser));
        UserSessionDB mySession = sessionRepository.save(mockSession(myUser));

        ContactCryptoDto expected = cryptoMapper.toPublicDto(myCrypto);

        MvcResult result = mockMvc.perform(
                get("/users/{userId}/crypto", myUser.getId())
                        .cookie(mockAccessCookie(mySession))
        ).andExpect(status().isOk()).andReturn();

        ContactCryptoDto userCrypto = objectMapper.readValue(result.getResponse().getContentAsString(), ContactCryptoDto.class);
        assertThat(userCrypto).isEqualTo(expected);
    }

    @Test
    void getUserCryptoSpecs_requiresAuth() throws Exception {
        mockMvc.perform(
                get("/users/{userId}/crypto", UUID.randomUUID())
        ).andExpect(status().isUnauthorized());
    }
}
