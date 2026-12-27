package dev.gatelyst.gateway;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** A real upstream and a real login provider on local ports. */
public final class TestServices {

  public static final String ISSUER = "https://login.example.com";
  public static final String AUDIENCE = "gatelyst-tests";
  public static final RSAKey KEY = newKey("known");
  static final AtomicInteger KEY_REQUESTS = new AtomicInteger();
  private static final HttpServer SERVER = start();
  private static volatile boolean keysAvailable = true;
  private static volatile RSAKey currentKey = KEY;
  /** What /status answers, and how often it was asked. */
  static final AtomicInteger STATUS = new AtomicInteger(200);
  static final AtomicInteger STATUS_REQUESTS = new AtomicInteger();

  private TestServices() {}

  public static String url() {
    return "http://127.0.0.1:" + SERVER.getAddress().getPort();
  }

  public static void keysAvailable(boolean available) {
    keysAvailable = available;
  }

  public static void useKey(RSAKey key) {
    currentKey = key;
  }

  static String tokenFor(String user) {
    return "Bearer " + token(validClaims().subject(user).build(), KEY);
  }

  public static JWTClaimsSet.Builder validClaims() {
    return new JWTClaimsSet.Builder().subject("user").issuer(ISSUER).audience(AUDIENCE)
        .expirationTime(Date.from(Instant.now().plusSeconds(600)));
  }

  public static String token(JWTClaimsSet claims, RSAKey key) {
    try {
      var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(), claims);
      jwt.sign(new RSASSASigner(key));
      return jwt.serialize();
    } catch (JOSEException e) {
      throw new IllegalStateException(e);
    }
  }

  public static RSAKey newKey(String id) {
    try {
      return new RSAKeyGenerator(2048).keyID(id).generate();
    } catch (JOSEException e) {
      throw new IllegalStateException(e);
    }
  }

  private static HttpServer start() {
    try {
      HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
      server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
      server.createContext("/", TestServices::describeRequest);
      server.createContext("/slow", TestServices::answerLate);
      server.createContext("/status", TestServices::answerWithStatus);
      server.createContext("/impatient", TestServices::hangUpOnUploads);
      server.createContext("/upload", TestServices::receiveUpload);
      server.createContext("/big", TestServices::sendALot);
      server.createContext("/keys", TestServices::sendKeys);
      server.start();
      return server;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static void describeRequest(HttpExchange exchange) throws IOException {
    var headers = exchange.getRequestHeaders();
    reply(exchange, "path=%s for=%s proto=%s forwarded=%s port=%s realIp=%s cdnIp=%s".formatted(
        exchange.getRequestURI().getRawPath(), headers.get("X-Forwarded-For"), headers.get("X-Forwarded-Proto"),
        headers.get("Forwarded"), headers.get("X-Forwarded-Port"), headers.get("X-Real-IP"),
        headers.get("CF-Connecting-IP")));
  }

  private static void answerLate(HttpExchange exchange) throws IOException {
    try {
      Thread.sleep(3_000);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    reply(exchange, "late");
  }

  private static void answerWithStatus(HttpExchange exchange) throws IOException {
    STATUS_REQUESTS.incrementAndGet();
    try (exchange) {
      byte[] body = "from upstream".getBytes(StandardCharsets.UTF_8);
      exchange.sendResponseHeaders(STATUS.get(), body.length);
      exchange.getResponseBody().write(body);
    }
  }

  /** Closes the connection when an upload does not arrive at once, like many servers do. */
  private static void hangUpOnUploads(HttpExchange exchange) throws IOException {
    if (exchange.getRequestHeaders().containsKey("Content-Length")) {
      exchange.close();
    } else {
      reply(exchange, "ok");
    }
  }

  /** Needs a moment after the upload, like a service that saves a file. */
  private static void receiveUpload(HttpExchange exchange) throws IOException {
    try (exchange) {
      exchange.getRequestBody().readAllBytes();
      if (STATUS.get() == 200) {
        Thread.sleep(700);
      }
      exchange.sendResponseHeaders(STATUS.get(), -1);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  /** More than network buffers hold, so a client that stops reading keeps the response open. */
  private static void sendALot(HttpExchange exchange) throws IOException {
    byte[] part = new byte[1024 * 1024];
    try (exchange) {
      exchange.sendResponseHeaders(STATUS.get(), 0);
      for (int i = 0; i < 30 && STATUS.get() == 200; i++) {
        exchange.getResponseBody().write(part);
      }
    }
  }

  private static void sendKeys(HttpExchange exchange) throws IOException {
    KEY_REQUESTS.incrementAndGet();
    if (!keysAvailable) {
      try (exchange) {
        exchange.sendResponseHeaders(500, -1);
      }
      return;
    }
    exchange.getResponseHeaders().set("Content-Type", "application/json");
    reply(exchange, new JWKSet(currentKey.toPublicJWK()).toString());
  }

  private static void reply(HttpExchange exchange, String text) throws IOException {
    byte[] body = text.getBytes(StandardCharsets.UTF_8);
    try (exchange) {
      exchange.sendResponseHeaders(200, body.length);
      exchange.getResponseBody().write(body);
    }
  }
}
