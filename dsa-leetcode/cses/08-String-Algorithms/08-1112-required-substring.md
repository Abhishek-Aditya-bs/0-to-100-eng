# 08. Required Substring

> **CSES 1112** · [Task page](https://cses.fi/problemset/task/1112)
> **Difficulty** ★★★★★ · **Pattern** KMP automaton DP, counted by
> complement
> **LeetCode cousin** Find All Good Strings (LC 1397) — the same KMP
> automaton, with digit-DP bounds bolted on top
> **Harness** BufferedReader is fine (input is two lines)

---

## 1. The problem

Count how many strings of length `n` over the 26-letter alphabet `A…Z`
contain a given pattern `p` (length `m`) as a substring. Report the
count modulo `10⁹ + 7`.

**Input.** First line: integer `n`. Second line: the pattern, length `m`.

**Output.** One integer: the count, mod `10⁹ + 7`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 1000` |
| `m` | `1 ≤ m ≤ 100` |
| alphabet | uppercase `A…Z` (26 letters) |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
6
ABCDB

Output
52
```

A length-6 string containing `ABCDB` is `ABCDBx` or `xABCDB`, and `x`
ranges over 26 letters: `26 + 26 = 52`. Nothing is double counted here,
but that is a property of *this* pattern — §3 is where it bites.

---

## 2. What is really being asked

**"Contains `p`" is the wrong thing to track; "avoids `p`" is the right
one.** Containment is a property of the whole string, so it has no
useful incremental state. Avoidance does: a string avoids `p` exactly
while a left-to-right scanner never completes a match. Count the
avoiders and subtract:

```
answer = 26ⁿ − (number of length-n strings that avoid p)
```

**Read it as:** total minus bad. `26ⁿ` is every string of length `n`
over the alphabet, and the second term is what the DP computes.

**The state you need is one number: how much of `p` is matched.** After
reading a prefix of your string, the only thing that matters for the
future is the length of the longest suffix of what you have typed that
is also a prefix of `p`. That is `m + 1` states, and the transition
between them is the **KMP automaton** — the prefix function turned into
a total function on `(state, letter)`.

So this is a path count, not a string search: count walks of length `n`
from state `0` that never visit the accepting state. Pattern matching is
demoted to a transition-table generator.

---

## 3. Brute force

Two honest first ideas; the second one is the interesting failure.

**Idea 1 — enumerate** all `26ⁿ` strings and test each. At `n = 1000`
that is `26¹⁰⁰⁰ ≈ 10¹⁴¹⁴`. Even `n = 20` is `10²⁸`. No machine exists.

**Idea 2 — count placements.** "The pattern can start at any of
`n − m + 1` positions, and the other `n − m` characters are free, so the
answer is `(n − m + 1) · 26^(n−m)`." This is `O(log n)` and **wrong**,
because a string with two occurrences is counted twice:

```
n = 4, p = "AA"
placements: 3 × 26² = 2028
truth      :          1976    (verified by enumeration)
gap        :            52 = 25 ("AAAx") + 25 ("xAAA")
                              + 2 ("AAAA", counted 3 times)
```

**Read it as:** the overcount is exactly the strings whose occurrences
of `AA` overlap. Inclusion–exclusion is no rescue: the intersection
terms depend on the pattern's own self-overlap structure, which *is* the
prefix function. You end up at KMP either way, so go there directly.

---

## 4. Optimal approach

### 4.1 The failure links

The prefix function `fail[j]` is the length of the longest proper prefix
of `p[0…j)` that is also a suffix of it. Following it repeatedly gives
the chain of *all* borders — every fallback the matcher could take:

```
  p  =   A   B   A   B
 state 0   1   2   3   4 = HIT
 fail  -   0   0   1   2

 fail chain from 3:  3 ──▶ 1 ──▶ 0
 fail chain from 4:  4 ──▶ 2 ──▶ 0

 state 3 means "ABA is matched".  On the wrong letter you do not
 restart at 0 — "A" is still a live prefix, so you land on 1.
```

For the sample pattern `ABCDB` every `fail[j]` is `0`: no proper prefix
of it is also a suffix. A pattern with no self-overlap cannot occur
twice inside 6 characters, which is exactly why the sample answer is the
clean `26 + 26`.

### 4.2 The automaton

Turn the fallback chain into a flat table so each step is `O(1)`:

```
 go[j][c] = j + 1            if j < m and p[j] == c
          = 0                if j == 0
          = go[fail[j]][c]   otherwise
```

**Read it as:** if the letter extends the match, extend it; from the
empty state a non-matching letter goes nowhere; otherwise ask the
longest border what *it* would do, and it has already been computed
because `fail[j] < j`.

- `j` — current state, the length of the matched prefix
- `c` — the letter just read, `0…25`
- `go` — an `(m+1) × 26` `int[][]`, 2626 entries at the limit

### 4.3 The DP

`dp[i][j]` = number of length-`i` strings that have **not yet** contained
`p` and whose automaton state is `j`. Start `dp[0][0] = 1`.

```
 for every state j < m and every letter c:
     k = go[j][c]
     if k < m:  dp[i+1][k] += dp[i][j]      (mod 10⁹+7)
     if k == m: drop it — the pattern just appeared
```

**Read it as:** state `m` is a trapdoor — any string stepping into it
leaves the count forever, so whatever survives `n` steps is an avoider.

**Invariant.** After step `i`, `Σⱼ dp[i][j]` counts the length-`i`
strings with no occurrence of `p`, partitioned by matched suffix length.

### 4.4 Worked trace, `n = 3`, `p = "AB"`

States `0` (nothing) and `1` (`A` matched). `go[0][A]=1`, `go[0][*]=0`,
`go[1][A]=1`, `go[1][B]=2`=HIT, `go[1][*]=0`.

```
 i=0  dp = [1, 0]
 i=1  from 0 (1):   A→1 : 1     25 others→0 : 25
      dp = [25, 1]
 i=2  from 0 (25):  A→1 : 25    25 others→0 : 625
      from 1 (1):   A→1 : 1     24 others→0 : 24   (B dropped)
      dp = [649, 26]
 i=3  dp = [649·25 + 26·24, 649 + 26] = [16849, 675]
 avoid  = 17524      answer = 26³ − 17524 = 52     ✓
```

At state `1` only 24 letters drop you to state `0`: `A` keeps you at
`1`, `B` completes the pattern and is discarded. That asymmetry is the
entire DP.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Arrays;

public class Main {

    static final int MOD = 1_000_000_007;

    public static void main(String[] args) throws IOException {
        // 00-Java-Toolkit.md §3.1: two lines in, one number out
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        int n = Integer.parseInt(br.readLine().trim());
        char[] pat = br.readLine().trim().toCharArray();
        int m = pat.length;

        // ---- prefix function: fail[len] = longest border ----
        int[] fail = new int[m + 1];
        for (int i = 1, k = 0; i < m; i++) {
            while (k > 0 && pat[i] != pat[k]) k = fail[k];
            if (pat[i] == pat[k]) k++;
            fail[i + 1] = k;
        }

        // ---- KMP automaton: go[state][letter] ----
        int[][] go = new int[m + 1][26];
        for (int j = 0; j <= m; j++)
            for (int c = 0; c < 26; c++)
                go[j][c] = (j < m && pat[j] - 'A' == c) ? j + 1
                         : (j == 0 ? 0 : go[fail[j]][c]);

        // ---- count strings that never reach state m ----
        long[] dp = new long[m], nx = new long[m];
        dp[0] = 1;
        for (int i = 0; i < n; i++) {
            Arrays.fill(nx, 0L);
            for (int j = 0; j < m; j++) {
                long v = dp[j];
                if (v == 0) continue;
                for (int c = 0; c < 26; c++) {
                    int k = go[j][c];
                    if (k < m) nx[k] = (nx[k] + v) % MOD;
                }
            }
            long[] t = dp; dp = nx; nx = t;   // swap, no realloc
        }

        long avoid = 0;
        for (int j = 0; j < m; j++) avoid = (avoid + dp[j]) % MOD;
        System.out.println((power(26, n) - avoid + MOD) % MOD);
    }

    // binary exponentiation (00-Java-Toolkit.md §6)
    static long power(long b, long e) {
        long r = 1; b %= MOD;
        while (e > 0) {
            if ((e & 1) == 1) r = r * b % MOD;
            b = b * b % MOD;
            e >>= 1;
        }
        return r;
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at n=1000, m=100 |
|---|---|---|---|
| Enumerate strings | `O(26ⁿ·n)` | `O(n)` | `10¹⁴¹⁴`, impossible |
| Placements × `26^(n−m)` | `O(log n)` | `O(1)` | fast and **wrong** |
| KMP automaton DP | `O(n·m·26)` | `O(m·26)` | 2.6·10⁶ ops, ~5 ms |

The automaton is `101 × 26` ints (10 kB) and the DP keeps two
`long[100]` rows. Nothing is near a limit — the difficulty is entirely
in seeing the state.

---

## 7. Gotchas

- **The alphabet is uppercase.** Index with `pat[j] - 'A'`; `'a'` gives
  negative indices and an exception people misread as a logic bug.
- **Build `go` with `j` ascending.** `go[fail[j]][c]` is valid only
  because `fail[j] < j` for `j ≥ 1`, so that row already exists.
- **Subtraction mod can go negative.** `26ⁿ − avoid` needs
  `(… + MOD) % MOD`; Java's `%` keeps the dividend's sign (toolkit §6).
- **`m > n` needs no special case.** The DP never reaches state `m`,
  `avoid` equals `26ⁿ`, and the answer falls out as `0`.
- **Do not put the `while (k > 0 …)` fallback inside the DP loop.** That
  is `O(n·m²·26)`; the flat table is the whole point of `go`.
- **Keep `dp` as `long`.** Entries stay under `10⁹`, but `nx[k] + v`
  reaches `2·10⁹` before the modulo and overflows `int` (trap 3).

---

## 8. Interview angle

- **What gets probed.** They let you propose "count the placements",
  then hand you `p = "AAA"`, `n = 5`. The move once you see the double
  count is *not* inclusion–exclusion — it is "count the complement with
  an automaton". Saying that sentence is the signal.
- **The follow-up.** "Now forbid *several* patterns." The DP is
  unchanged; swap the KMP automaton for an **Aho-Corasick** automaton
  over the pattern set — same `go[state][letter]` shape, states = trie
  nodes. That is the bridge to files 10 and 11 in this folder.
- **The scaling follow-up.** "What if `n` is `10¹⁸`?" The DP is a fixed
  linear map on `m` states, so raise its `m × m` transition matrix to
  the `n`-th power: `O(m³ log n)` ≈ `6·10⁷` at `m = 100`. Spotting a
  linear recurrence inside a DP is a senior-level tell.
- **Transfers to.** LC 1397 (Find All Good Strings) is this DP plus
  tight/loose digit-DP flags; LC 28 and LC 686 are the plain-KMP
  warm-ups underneath it.
