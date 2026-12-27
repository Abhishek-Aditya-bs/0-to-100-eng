# 12. Creating Strings II

> **CSES 1715** · [Task page](https://cses.fi/problemset/task/1715)
> **Difficulty** ★★☆☆☆ · **Pattern** Multinomial coefficient mod p
> **LeetCode cousin** Permutations II — LC 47
> **Harness** FastIO required

## 1. The problem

Given one lowercase string of length `n`, count how many **distinct**
strings can be formed by rearranging its characters. Repeated letters
make rearrangements collide, so the answer is smaller than `n!`
whenever any letter appears twice.

**Input.** One line: a string of length `n`, characters `a`–`z`.
**Output.** The number of distinct strings, modulo `10⁹ + 7`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁶` |
| Alphabet | `a`–`z`, 26 letters |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
aabac

Output:
20
```

`aabac` has `a×3`, `b×1`, `c×1`. Five slots would give `5! = 120`
orderings if the three `a`s were distinguishable; they are not, so
each real string is counted `3! = 6` times, and `120 / 6 = 20`.

## 2. What is really being asked

**Count the labelled objects, then divide by the overcount.** That is
the whole problem. Pretend the three `a`s are `a₁ a₂ a₃`; then every
arrangement is a genuine permutation and there are exactly `n!` of
them. Now erase the labels and ask how many labelled arrangements
collapse onto each unlabelled one.

**The overcount factor is a product, not a sum.** The `a`s can be
permuted among their own positions in `3!` ways *independently* of
what the `b`s and `c`s do, so the collapse factor multiplies:
`3! · 1! · 1!`.

**This is the multinomial coefficient wearing a string costume.**
Once you see it, the code is `00-Java-Toolkit.md` §6 plus a 26-slot
tally — no string manipulation happens at all.

## 3. Brute force

**The honest first idea.** Generate every permutation, put each into
a `HashSet<String>`, print the set size. It is what "count the
different strings" literally says, and for `n ≤ 8` it is what you
would actually write.

**Cost.** Time `O(n! · n)`, space `O(n! · n)`.

```
n = 20   ⇒  20! ≈ 2.4·10¹⁸ permutations
n = 10⁶  ⇒  the count has ~5 570 000 digits
Java does ~10⁸ ops/s  ⇒  dead at n ≈ 12, forever after
```

**The better-but-still-dead variant** is backtracking with duplicate
pruning (the LC 47 technique): sort the characters, and at each depth
skip a letter you already placed at that depth. That enumerates each
distinct string exactly once — optimal *for enumeration* — and still
produces `20` items for `aabac` but `10^(10⁶)` items at the limit.

**The lesson:** the answer is a number, not a list. Anything that
touches one string per unit of answer is disqualified by the size of
the answer alone, before you look at the clock.

## 4. Optimal approach

**Step 1 — the counting theorem.** For a multiset with `n` items
where letter `c` appears `k_c` times:

```
                    n!
distinct orders = ───────────
                  Π  (k_c)!
                  c
```

**Read it as:** all `n!` labelled orders, divided by the number of
relabellings that leave the visible string unchanged.

- `k_c` — how many times letter `c` occurs; `Σ k_c = n`
- `Π` — product over the 26 letters (letters with `k_c = 0` or `1`
  contribute `0! = 1! = 1` and are harmless)

**Worked numeric example — `aab`.** `n = 3`, `k_a = 2`, `k_b = 1`:

```
3! / (2! · 1!) = 6 / 2 = 3
```

Enumerate by hand to check:

```
┌────────────┬──────────────────────────┐
│ labelled   │ visible string           │
├────────────┼──────────────────────────┤
│ a₁ a₂ b    │ aab  ┐ same string,      │
│ a₂ a₁ b    │ aab  ┘ counted twice     │
│ a₁ b a₂    │ aba  ┐                   │
│ a₂ b a₁    │ aba  ┘                   │
│ b a₁ a₂    │ baa  ┐                   │
│ b a₂ a₁    │ baa  ┘                   │
└────────────┴──────────────────────────┘
       6 labelled  →  3 distinct, factor 2! = 2
```

The `2!` is not a guess: it is exactly the number of ways to permute
`a₁, a₂` inside their fixed positions.

**Step 2 — division becomes multiplication.** The answer must come out
mod `10⁹+7`, so the `/` is a modular inverse. `10⁹+7` is prime, so
Fermat's little theorem gives `x⁻¹ ≡ x^(p−2)` and

```
answer = fact[n] · invFact[k_a] · invFact[k_b] · … · invFact[k_z]
```

all mod `p`. That is one factorial lookup and at most 26
multiplications.

**Step 3 — the table.** Build `fact` forward and `invFact` backward,
exactly as in `11-1079`:

```
fact[0] = 1;   fact[i] = fact[i−1]·i
invFact[N] = inv(fact[N])          ← one power call
invFact[i−1] = invFact[i]·i        ← because 1/(i−1)! = i/i!
```

**Invariant.** `cnt[c]` always holds the number of `c`s read so far,
and `Σ cnt[c] = n`; the final product therefore divides `n!` by every
letter's internal permutations exactly once.

**Do not build a `String`.** At `n = 10⁶` the tally is the only thing
you need — read bytes straight from the buffer into `cnt[26]` and
never allocate the character array at all.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int MOD = 1_000_000_007;
    static final int A = 1_000_001;   // exclusive bound

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int[] cnt = new int[26];
        int n = io.tallyLowercase(cnt);   // no String allocated

        long[] fact = new long[A];
        fact[0] = 1;
        for (int i = 1; i < A; i++) fact[i] = mul(fact[i - 1], i);

        long ans = fact[n];
        for (int c = 0; c < 26; c++) {
            ans = mul(ans, inv(fact[cnt[c]]));
        }
        io.println(ans);
        io.flush();
    }

    // ---------- toolkit section 6 helpers ----------
    static long mul(long x, long y) { return x * y % MOD; }

    static long power(long b, long e, long m) {
        long r = 1;
        b %= m;
        while (e > 0) {
            if ((e & 1) == 1) r = r * b % m;
            b = b * b % m;
            e >>= 1;
        }
        return r;
    }

    // valid because MOD is prime (Fermat)
    static long inv(long a) { return power(a, MOD - 2, MOD); }

    // ---------- reusable harness ----------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;
        private final StringBuilder sb = new StringBuilder();

        FastIO() { in = new DataInputStream(System.in); }

        private int read() throws IOException {
            if (ptr == len) {
                len = in.read(buf, 0, buf.length);
                ptr = 0;
                if (len <= 0) return -1;
            }
            return buf[ptr++];
        }

        // read one a-z token, tally it, return its length
        int tallyLowercase(int[] cnt) throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            int n = 0;
            while (c > ' ') { cnt[c - 'a']++; n++; c = read(); }
            return n;
        }

        void println(Object o) { sb.append(o).append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

Only 26 `inv` calls happen, so the backward `invFact` loop is not
worth its own array here — that trick pays off when you need
thousands of inverses, as in `11-1079`.

## 6. Complexity

| Approach | Time | Space | Verdict at n = 10⁶ |
|---|---|---|---|
| Enumerate into a set | `O(n! · n)` | `O(n! · n)` | dead past n ≈ 12 |
| Dedup backtracking | `O(answer · n)` | `O(n)` | answer has 10⁶ digits |
| Multinomial formula | `O(n + 26 log p)` | `O(n)` | ~10⁶ ops, ~30 ms |

The `26 log p` term is 26 binary exponentiations, about 780
multiplications — free next to the `10⁶`-step factorial build.

## 7. Gotchas

- **`0!` is `1`, not `0`.** Any letter absent from the input has
  `cnt[c] = 0`, and `fact[0]` must be initialised to `1` before the
  forward loop or every answer becomes `0`.
- **Size the factorial table by `n`, not by the alphabet.** `fact`
  must reach `n = 10⁶`; a `26`-long table compiles fine and indexes
  out of bounds on the first real test.
- **Do not allocate the string.** `io.next()` returning a `String` of
  `10⁶` characters costs a few MB and a `StringBuilder` resize storm.
  Tallying bytes in place avoids both.
- **`mul` must stay in `long`.** `fact[i-1] * i` with `fact` declared
  `int[]` wraps negative around `i ≈ 13`, and `% MOD` on a negative
  `int` returns a negative — a wrong answer, not an exception.
- **Trailing newline / carriage return.** `c > ' '` stops on `\n`
  (10) and `\r` (13) alike, so a Windows-style test file does not
  smuggle a `\r` into `cnt[]` and corrupt index `13 − 'a'`.

## 8. Interview angle

- **What is probed:** can you spot that "count the distinct
  arrangements" is a division, not an enumeration? The tell is the
  answer's size — if the count would not fit in a `long`, the
  interviewer is asking for a formula.
- **The follow-up:** "now count the distinct arrangements with no two
  identical letters adjacent." That breaks the clean formula and
  forces inclusion-exclusion or a DP over the 26 counts — a genuinely
  harder problem, and the natural next question.
- **The second follow-up:** "print the `k`-th arrangement in
  lexicographic order." Now you walk letters greedily, at each step
  counting the multinomial of the remaining multiset — the same
  formula used as a ranking oracle, which is exactly the trick in
  `15-3397` (Permutation Order).
- **Transfers to:** LC 47 (Permutations II) is the enumeration twin;
  the counting version shows up whenever a problem says "how many
  different" over a multiset.
