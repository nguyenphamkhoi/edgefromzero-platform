# Good and bad tests

The examples use JUnit 5 and AssertJ, with the names of this repository's domain. They show the shape of a test, not real code.

## Good tests

**Behaviour through the public interface**: the test drives the module the way a caller does.

```java
// GOOD: tests observable behaviour of the aggregate
@Test
void close_exitBelowEntryOnLong_negativeRMultiple() {
    // Arrange
    var trade = aLongTrade().entry("2000.00").stopLoss("1990.00").size("1.0").build();

    // Act
    trade.close(price("1995.00"), clock);

    // Assert
    assertThat(trade.rMultiple()).isEqualByComparingTo("-0.50");
}
```

Characteristics:

- Tests behaviour callers care about
- Uses the public methods only
- Survives internal refactors
- Describes WHAT, not HOW
- One logical assertion per test

## Bad tests

**Implementation-detail tests**: coupled to internal structure.

```java
// BAD: tests that a collaborator was called, not what happened
@Test
void close_callsRiskCalculator() {
    var calculator = mock(RiskCalculator.class);
    var trade = new Trade(calculator, ...);

    trade.close(price("1995.00"), clock);

    verify(calculator).rMultiple(any());
}
```

Red flags:

- Mocking internal collaborators (your own classes)
- Testing private methods (or making them package-private just for the test)
- Asserting on call counts or order
- Test breaks when refactoring without behaviour change
- Test name describes HOW, not WHAT
- Verifying through external means instead of the interface

```java
// BAD: bypasses the interface to verify
@Test
void register_savesRow() {
    service.register(new RegisterCommand("an@example.com", "Secret#123"));
    var count = jdbc.queryForObject("select count(*) from users where email = ?", Integer.class, "an@example.com");
    assertThat(count).isEqualTo(1);
}

// GOOD: verifies through the interface
@Test
void register_newEmail_accountCanBeFound() {
    var id = service.register(new RegisterCommand("an@example.com", "Secret#123"));
    assertThat(service.findAccount(id).email()).isEqualTo("an@example.com");
}
```

**Tautological tests**: the expected value restates the implementation, so the test passes by construction.

```java
// BAD: expected value recomputed the way the code computes it
@Test
void netResult_subtractsFees() {
    var trade = aClosedTrade().grossResult("120.00").commission("3.50").swap("-1.20").build();
    var expected = trade.grossResult().subtract(trade.commission()).add(trade.swap());
    assertThat(trade.netResult()).isEqualTo(expected);
}

// GOOD: expected value is an independent, known literal
@Test
void netResult_commissionAndNegativeSwap_grossMinusBoth() {
    var trade = aClosedTrade().grossResult("120.00").commission("3.50").swap("-1.20").build();
    assertThat(trade.netResult()).isEqualByComparingTo("115.30");
}
```
