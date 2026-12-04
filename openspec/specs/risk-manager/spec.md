# Risk Manager Specification

## Purpose

Computes stop, target, position size, and reward-risk ratio for a trade signal, applying structural and ATR-based guards so a signal becomes a complete, risk-controlled trade plan.

## Requirements

### Requirement: Buy stop
For a BUY signal, the stop SHALL be entry minus the ATR multiplier times ATR, clamped upward to the last confirmed swing low when one is known.

#### Scenario: Buy ATR stop
- **WHEN** a BUY signal has entry 100, ATR 2, multiplier 1.5, and last swing low 96
- **THEN** the stop is max(100 − 3, 96) = 97.

#### Scenario: Buy stop clamped to swing low
- **WHEN** the ATR stop (92.5) would be below the last swing low (96)
- **THEN** the stop is clamped up to 96.

#### Scenario: Buy without a swing low
- **WHEN** no swing low is known
- **THEN** the stop is the unclamped ATR stop (97).

### Requirement: Sell stop
For a SELL signal, the stop SHALL be entry plus the ATR multiplier times ATR, clamped downward to the last confirmed swing high when one is known.

#### Scenario: Sell ATR stop
- **WHEN** a SELL signal has entry 100, ATR 2, multiplier 1.5, and last swing high 104
- **THEN** the stop is min(100 + 3, 104) = 103.

#### Scenario: Sell without a swing high
- **WHEN** no swing high is known
- **THEN** the stop is the unclamped ATR stop.

### Requirement: Target and reward-risk ratio
The target SHALL be entry plus the target reward-risk times stop distance for BUY, and entry minus the same product for SELL; the reward-risk ratio SHALL equal the configured target reward-risk.

#### Scenario: Buy target
- **WHEN** a BUY signal has entry 100, stop 97 (stop distance 3), and target reward-risk 2.0
- **THEN** the target is 106 and the reward-risk ratio is 2.0.

#### Scenario: Sell target
- **WHEN** a SELL signal has entry 100, stop 103, and target reward-risk 2.0
- **THEN** the target is 94.

### Requirement: Position size
The position size SHALL equal equity times risk percent divided by 100, divided by the stop distance.

#### Scenario: Fixed-fraction sizing
- **WHEN** equity is 10000, risk percent is 1.0, and stop distance is 3
- **THEN** the size is approximately 33.3.

### Requirement: Risk validation
Attaching risk SHALL reject a signal with a specific reason when: ATR is not positive ("no valid ATR"), the stop distance is below the minimum percent of the entry ("stop too tight"), equity or risk percent is not positive ("invalid risk parameters"), or the computed size is below the minimum ("position size below minimum").

#### Scenario: Zero ATR
- **WHEN** ATR is not positive
- **THEN** the signal is rejected with "no valid ATR".

#### Scenario: Stop too tight
- **WHEN** stop distance divided by entry times 100 is below the minimum stop distance percent
- **THEN** the signal is rejected with "stop too tight".

#### Scenario: Invalid risk parameters
- **WHEN** equity or risk percent is not positive
- **THEN** the signal is rejected with "invalid risk parameters".

#### Scenario: Size below minimum
- **WHEN** the computed size is below the configured minimum
- **THEN** the signal is rejected with "position size below minimum".

### Requirement: Immutable completion
Attaching risk SHALL return a new completed signal with stop, target, size, and reward-risk filled in, SHALL NOT mutate the input signal or change its direction, and SHALL NOT perform I/O.

#### Scenario: New signal returned
- **WHEN** risk is attached to a signal
- **THEN** a new signal with stop, target, size, and reward-risk is returned and the input signal is unchanged.

### Requirement: Risk configuration validation
The risk configuration SHALL throw IllegalArgumentException at construction when: the ATR multiplier is not positive, the target reward-risk is below 1, the risk percent is outside (0, 100], the minimum stop distance percent is negative, the minimum size is not positive, or equity is not positive.

#### Scenario: Invalid multiplier
- **WHEN** the ATR multiplier is constructed not positive
- **THEN** construction throws IllegalArgumentException.

#### Scenario: Sub-unity reward target
- **WHEN** the target reward-risk is constructed below 1
- **THEN** construction throws IllegalArgumentException.

#### Scenario: Invalid risk percent
- **WHEN** the risk percent is constructed outside (0, 100]
- **THEN** construction throws IllegalArgumentException.
