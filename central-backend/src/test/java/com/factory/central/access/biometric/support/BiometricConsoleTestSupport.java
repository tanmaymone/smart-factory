package com.factory.central.access.biometric.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockPart;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

public final class BiometricConsoleTestSupport {

  public static final byte[] FACE_IMAGE = new byte[] {(byte) 0xff, (byte) 0xd8, (byte) 0xff, (byte) 0xd9};

  private BiometricConsoleTestSupport() {}

  public static void enrollConsoleFace(MockMvc adminMvc, MockMvc anonymousMvc, ObjectMapper mapper, String actorId)
      throws Exception {
    MvcResult tokenResult = adminMvc
        .perform(post("/api/access/actors/" + actorId + "/biometric/enrollment-tokens")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"purpose\":\"FACE\",\"target\":\"CONSOLE\"}"))
        .andExpect(status().isCreated())
        .andReturn();
    String enrollmentToken = mapper.readTree(tokenResult.getResponse().getContentAsString())
        .get("enrollmentToken")
        .asText();
    MockMultipartFile image = new MockMultipartFile("image", "face.jpg", "image/jpeg", FACE_IMAGE);
    anonymousMvc
        .perform(multipart("/api/auth/enroll/face")
            .file(image)
            .part(new MockPart("enrollmentToken", enrollmentToken.getBytes(StandardCharsets.UTF_8))))
        .andExpect(status().isOk());
  }

  public static String issueFaceLoginChallenge(MockMvc anonymousMvc, ObjectMapper mapper, String actorId)
      throws Exception {
    MvcResult challenge = anonymousMvc
        .perform(post("/api/auth/face/challenge")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"actorId\":\"" + actorId + "\"}"))
        .andExpect(status().isOk())
        .andReturn();
    JsonNode body = mapper.readTree(challenge.getResponse().getContentAsString());
    return body.get("challengeId").asText();
  }

  public static MvcResult faceVerify(
      MockMvc anonymousMvc, String challengeId, byte[] imageBytes) throws Exception {
    MockMultipartFile image = new MockMultipartFile("image", "probe.jpg", "image/jpeg", imageBytes);
    return anonymousMvc
        .perform(multipart("/api/auth/face/verify")
            .file(image)
            .part(new MockPart("challengeId", challengeId.getBytes(StandardCharsets.UTF_8))))
        .andReturn();
  }
}