# When to mock

Mock at **system boundaries** only:

- Outside services behind a port: mail (`EmailSender`), OAuth providers, the captcha verifier, the chart image reader
  (OCR), file storage when the test is not about storage: pass a fake implementation, or a Mockito stub (a new test
  library such as WireMock needs the user's approval and an ADR, CODING_RULES → Do not)
- Another module's facade, when the test is about this module only
- Time: inject a fixed `Clock` (`Clock.fixed(...)`); never `Instant.now()` (CODING_RULES)
- Randomness and generated IDs, when the test asserts on them

Do not mock:

- Your own classes inside the module (aggregates, value objects, application services, mappers)
- Internal collaborators
- The database: use the real PostgreSQL through `PostgresTestBase` (Testcontainers, never H2); events through the real
  outbox and the in-process delivery helper

## Designing for mockability

At system boundaries, design interfaces that are easy to replace in a test.

**1. Use dependency injection (constructor injection, as CODING_RULES requires)**

```java
// Easy to replace in a test
@RequiredArgsConstructor
class PasswordResetService {
    private final MailSender mailSender;   // a port: a test passes a fake
    private final Clock clock;
}

// Hard to replace
class PasswordResetService {
    private final MailSender mailSender = new SmtpMailSender(System.getenv("SMTP_HOST"));
}
```

**2. Prefer specific operations over a generic client**

Give each external operation its own method instead of one generic method with conditional logic:

```java
// GOOD: each method is independently stubbable, and the test shows which call it exercises
interface ChartImageReader {
    ChartReading read(StoredImage image);
}

// BAD: stubbing needs conditional logic inside the fake
interface OcrClient {
    JsonNode get(String path, Map<String, String> query);
}
```

The specific approach means:

- Each stub returns one specific shape
- No conditional logic in test setup
- Easier to see which endpoints a test exercises
- Type safety per endpoint
