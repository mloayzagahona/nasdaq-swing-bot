# Decision Engine Specification

## Purpose

Evaluates market events (swing, trend, sentiment) and emits trade signals with confidence and rejection rationale, enabling the bot to move from detection to decision.

## Requirements

### Requirement: Evaluation inputs
The system SHALL evaluate a trade candidate only from the following inputs: a swing event, a current quote, a sentiment score in the range [-1, +1], an indicator context, a decision configuration, and the timestamp of the last emitted signal.

#### Scenario: Swing high triggers evaluation
- **WHEN** a confirmed swing HIGH event is supplied together with a quote, sentiment score, indicator context, decision configuration, and last-signal timestamp
- **THEN** the system evaluates the candidate and produces a trade signal.

#### Scenario: Swing low triggers evaluation
- **WHEN** a confirmed swing LOW event is supplied with the same inputs
- **THEN** the system evaluates the candidate and produces a trade signal.

#### Scenario: Inputs carry evaluation context
- **WHEN** the evaluation runs
- **THEN** the swing event provides the trigger and price levels, the quote provides the current price and day range, the indicator context provides ATR and trend direction, and the decision configuration provides thresholds, cooldown, permitted directions, and entry policy.

### Requirement: Candidate direction from swing type
The candidate direction SHALL be BUY when the swing event type is HIGH, and SELL when the swing event type is LOW.

#### Scenario: High maps to buy
- **WHEN** the swing event type is HIGH
- **THEN** the candidate direction is BUY.

#### Scenario: Low maps to sell
- **WHEN** the swing event type is LOW
- **THEN** the candidate direction is SELL.

### Requirement: Entry price
The entry price SHALL be the current quote price when the entry policy is AT_SIGNAL (the default), and SHALL be the swing event price when the entry policy is AT_EXTREME.

#### Scenario: Default entry at current price
- **WHEN** the entry policy is AT_SIGNAL
- **THEN** the entry equals the current quote price.

#### Scenario: Entry at the extreme
- **WHEN** the entry policy is AT_EXTREME
- **THEN** the entry equals the swing event price.

### Requirement: Trend vote
The trend vote SHALL be AGREE when the trend direction matches the candidate (up for BUY, down for SELL), DISAGREE when the trend direction is opposite, and NONE when the trend is flat.

#### Scenario: Trend agrees with candidate
- **WHEN** the trend direction is up and the candidate direction is BUY
- **THEN** the trend vote is AGREE.

#### Scenario: Trend opposes candidate
- **WHEN** the trend direction is down and the candidate direction is BUY
- **THEN** the trend vote is DISAGREE.

#### Scenario: Flat trend abstains
- **WHEN** the trend direction is flat
- **THEN** the trend vote is NONE.

### Requirement: Sentiment vote
The sentiment vote SHALL be AGREE when the sentiment score sign matches the candidate and the score magnitude is at least the sentiment threshold, DISAGREE when the sign is opposite and the magnitude is at least the threshold, and NONE when the magnitude is below the threshold.

#### Scenario: Sentiment agrees with candidate
- **WHEN** the sentiment score is positive, at least the threshold, and the candidate direction is BUY
- **THEN** the sentiment vote is AGREE.

#### Scenario: Sentiment opposes candidate
- **WHEN** the sentiment score is negative, its magnitude at least the threshold, and the candidate direction is BUY
- **THEN** the sentiment vote is DISAGREE.

#### Scenario: Weak sentiment abstains
- **WHEN** the sentiment score magnitude is below the threshold
- **THEN** the sentiment vote is NONE.

### Requirement: Confluence score
The signal confidence SHALL equal the number of AGREE votes divided by the number of available (non-NONE) votes, and SHALL be 0.0 when no votes are available.

#### Scenario: Full agreement
- **WHEN** both the trend and sentiment votes are AGREE
- **THEN** the confidence is 1.0.

#### Scenario: Split agreement
- **WHEN** one of two available votes is AGREE and the other is DISAGREE
- **THEN** the confidence is 0.5.

#### Scenario: No confirmations
- **WHEN** neither the trend nor sentiment vote is available
- **THEN** the confidence is 0.0.

### Requirement: Direction whitelist
The system SHALL reject a candidate whose direction is not in the configured allowed directions, emitting HOLD with the rejection reason "direction not allowed".

#### Scenario: Disallowed direction
- **WHEN** the allowed directions exclude SELL and the candidate direction is SELL
- **THEN** the signal is HOLD with the rejection reason "direction not allowed".

### Requirement: Cooldown
The system SHALL reject candidates for evaluation while the elapsed time since the last non-HOLD signal is less than the configured cooldown, emitting HOLD with the rejection reason "cooldown".

#### Scenario: Signal within cooldown
- **WHEN** the elapsed time since the last signal is less than the cooldown
- **THEN** the candidate yields HOLD with the rejection reason "cooldown".

#### Scenario: After cooldown window
- **WHEN** the elapsed time since the last signal is at least the cooldown
- **THEN** the candidate is not blocked by the cooldown.

### Requirement: Minimum confluence gate
The system SHALL emit the candidate direction with an empty rejection reason when confidence is at least the minimum confluence and no other gate rejects; otherwise it SHALL emit HOLD with a reason stating the shortfall.

#### Scenario: Passes threshold
- **WHEN** confidence is at least the minimum confluence and no other gate rejects
- **THEN** the signal direction is the candidate with an empty rejection reason.

#### Scenario: Below threshold
- **WHEN** confidence is below the minimum confluence
- **THEN** the signal is HOLD with a reason containing "confluence below threshold".

#### Scenario: No confirming votes
- **WHEN** neither the trend nor sentiment vote is available
- **THEN** the signal is HOLD with the rejection reason "insufficient confluence".

#### Scenario: All votes oppose
- **WHEN** all available votes oppose the candidate
- **THEN** the signal is HOLD with a reason enumerating the opposing votes.

### Requirement: Signal output content
Every emitted signal SHALL carry a confidence value between 0.0 and 1.0 inclusive and a rationale list describing the swing event, the entry policy and value, the trend vote, the sentiment vote, and the rejection reason when the signal is HOLD.

#### Scenario: Signal carries confidence and rationale
- **WHEN** a signal is emitted
- **THEN** it includes a confidence value in [0.0, 1.0] and a rationale covering swing, trend, sentiment, and any rejection reason.

### Requirement: Deterministic evaluation
Evaluation SHALL be a pure function of its inputs: no I/O, no hidden market state, and no persistence during evaluation.

#### Scenario: Identical inputs identical output
- **WHEN** identical inputs are supplied twice
- **THEN** identical signals result and no external side effects occur.

### Requirement: Non-HOLD signal delivery content
When a non-HOLD signal is delivered, the delivered message SHALL include direction, entry, stop, target, size, confidence, reward-risk ratio, and the full rationale list.

#### Scenario: Delivered signal contains trade details
- **WHEN** a non-HOLD signal is delivered
- **THEN** the message includes all trade parameters and the rationale.

### Requirement: HOLD handling
HOLD signals SHALL be logged at INFO level with their rejection reason and SHALL NOT be delivered by email.

#### Scenario: Hold is not emailed
- **WHEN** a signal is HOLD
- **THEN** it is logged at INFO and no email is sent.

### Requirement: Signal timestamp persistence
The system SHALL persist the timestamp of the last non-HOLD signal through the existing alert-recording path and SHALL restore it after a restart for cooldown evaluation, with no second deduplication mechanism.

#### Scenario: Timestamp survives restart
- **WHEN** state is saved and later reloaded
- **THEN** the last signal timestamp is restored and used for cooldown evaluation.

### Requirement: Decision configuration validation
The decision configuration SHALL throw IllegalArgumentException at construction when: the minimum confluence is outside [0, 1], the sentiment threshold is outside [0, 1), or the cooldown is negative.

#### Scenario: Invalid confluence threshold
- **WHEN** the minimum confluence is constructed outside [0, 1]
- **THEN** construction throws IllegalArgumentException.

#### Scenario: Invalid cooldown
- **WHEN** the cooldown is constructed negative
- **THEN** construction throws IllegalArgumentException.

#### Scenario: Invalid sentiment threshold
- **WHEN** the sentiment threshold is constructed outside [0, 1)
- **THEN** construction throws IllegalArgumentException.
