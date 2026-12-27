# 22. Digit Queries

> **CSES 2431** · [Task page](https://cses.fi/problemset/task/2431)
> **Difficulty** ★★★☆☆ · **Pattern** Digit-block counting, positional decode
> **LeetCode cousin** Nth Digit (400)
> **Harness** BufferedReader is fine

---

## 1. The problem

Consider the infinite string made by writing every positive integer in
order, with no separators:

```
1 2 3 4 5 6 7 8 9 1 0 1 1 1 2 1 3 …
└───── 1..9 ─────┘ └10┘ └11┘ └12┘
```

For each query `k`, print the digit standing at position `k` of that
string. Positions are **1-indexed**.

**Input** — first line `q`, the number of queries. Then `q` lines,
each with one integer `k`.

**Output** — `q` lines, one digit each.

| Quantity | Bound |
|---|---|
| `q` | `1 ≤ q ≤ 1000` |
| `k` | `1 ≤ k ≤ 10¹⁸` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input        Output
3            7
7            4
19           1
12
```

Position 7 is the digit `7` (still inside the single-digit run).
Position 19 lands on the second digit of `14`, which is `4`. Position
12 lands on the second digit of `11`, which is `1`.

---

## 2. What is really being asked

**`k` goes to `10¹⁸`, which is the whole statement.** No array can be
that long, no loop can run that many times. When a bound is `10¹⁸` the
intended cost is `O(log k)` or `O(1)` — see the ops-budget table in
00-Java-Toolkit.md §5 — so the answer must be arithmetic, not search.

**The string has obvious block structure.** All one-digit numbers come
first, then all two-digit numbers, then all three-digit numbers. Each
block's *length in characters* is a closed form you can subtract off
in one step.

**So the problem is a two-level index decode.** Find which block `k`
falls into, then which number inside that block, then which digit
inside that number. Three integer divisions once you have peeled the
blocks — the same shape as converting a flat array index into
`(page, row, column)`.

**The whole difficulty is arithmetic hygiene.** Blocks are `long`,
`k` is `long`, and one of the block sizes overflows a signed `long` if
you compute it carelessly. §7 has the exact number.

---

## 3. Brute force

**The honest first idea.** Build the string until it is `k` characters
long, then index it.

**Cost.** Time `O(k)`, space `O(k)`.

```
k = 10¹⁸  ⇒  the string is 10¹⁸ characters
at 1 byte per character that is 10⁶ TB (memory limit: 512 MB)
⇒ MLE by a factor of ~2 × 10⁹
```

**Read it as:** the answer's position is a billion times larger than
any memory you will ever be given, so nothing that materialises the
string can work at any constant factor.

**The second idea — count without storing.** Walk `1, 2, 3, …`,
subtracting each number's digit count from `k`, and stop when `k` runs
out. No memory, still hopeless on time:

```
reaching position 10¹⁸ takes ~1.1 × 10¹⁷ numbers
Java does ~10⁸ simple ops/s ⇒ ~10⁹ s ⇒ ~35 years
```

**Read it as:** per-number iteration is `O(k / log k)`, which for a
`10¹⁸` bound is still astronomically over budget — you have to jump a
whole block at a time, not a number at a time.

- `10¹⁸` — one quintillion, the upper bound on `k`

**What the brute force is good for.** It is the reference
implementation. Generate the first few hundred thousand characters,
answer every `k` in that range both ways, and diff. That is exactly
how the off-by-one in §4 gets caught, and it takes ten lines.

---

## 4. Optimal approach

Count the digits each block contributes:

```
 d   numbers in block      how many       digits contributed
 ─   ────────────────      ────────       ──────────────────
 1   1 … 9                 9              9 × 1 =           9
 2   10 … 99               90             90 × 2 =        180
 3   100 … 999             900            900 × 3 =      2 700
 4   1000 … 9999           9 000          9 000 × 4 =   36 000
 …
 d   10^(d-1) … 10^d − 1   9 · 10^(d-1)   9 · 10^(d-1) · d
```

**Read it as:** there are exactly `9 · 10^(d-1)` numbers with `d`
digits and each contributes `d` characters, so that block is
`9 · 10^(d-1) · d` characters long.

- `d` — the number of decimal digits
- `10^(d-1)` — the smallest `d`-digit number

**The worked trace for `k = 19`.**

```
k = 19
 d = 1 : block is 9 chars.   19 > 9   ⇒ k := 19 − 9 = 10, d := 2
 d = 2 : block is 180 chars. 10 ≤ 180 ⇒ stop, the answer is here

 offset inside the block = k − 1  = 9
 which number            = 9 / 2  = 4   (the 5th one)
 the number itself       = 10 + 4 = 14
 which digit of it       = 9 % 2  = 1   (0-indexed)
 answer                  = "14"[1] = 4
```

**Read it as:** subtract `1` to turn the 1-indexed position into a
0-indexed offset, divide by `d` to find which number you are inside,
take the remainder to find which of its digits you want.

**The algorithm.**

1. Set `d = 1`, `count = 9` (numbers in the block), `start = 1` (the
   block's first number).
2. While `k > count · d`: `k -= count · d`, then `d++`,
   `count *= 10`, `start *= 10`.
3. Now `k` is a 1-indexed offset inside the `d`-digit block, so
   `num = start + (k − 1) / d`.
4. With `idx = (k − 1) % d`, the answer is digit `idx` of `num`
   counting from the left.

**Invariant.** At the top of the loop `k` is the 1-indexed position of
the target digit measured from the start of the `d`-digit block, and
`start = 10^(d-1)` is that block's first number.

**How far the loop runs.** Cumulative length through `d = 16` is about
`1.589 × 10¹⁷` characters and through `d = 17` about `1.689 × 10¹⁸`.
The seventeen-digit block already overshoots the maximum
`k = 10¹⁸`, so the loop always stops with `d ≤ 17` — never more than
17 iterations, and never touching the `d = 18` block whose size would
overflow a `long` (§7).


## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class Main {

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        int q = Integer.parseInt(br.readLine().trim());
        StringBuilder sb = new StringBuilder();
        while (q-- > 0) {
            long k = Long.parseLong(br.readLine().trim());
            int d = 1;
            long count = 9;    // how many d-digit numbers exist
            long start = 1;    // the first d-digit number
            // d < 18 guard: 9e17 * 18 would overflow a long
            while (d < 18 && k > count * d) {
                k -= count * d;
                d++;
                count *= 10;
                start *= 10;
            }
            long num = start + (k - 1) / d;   // which number
            int idx = (int) ((k - 1) % d);    // which digit of it
            sb.append(Long.toString(num).charAt(idx)).append('\n');
        }
        System.out.print(sb);
        System.out.flush();
    }
}
```

---


## 6. Complexity

| Approach | Time | Space | Verdict at k = 10¹⁸ |
|---|---|---|---|
| Build the string | `O(k)` | `O(k)` | 10⁶ TB, MLE |
| Count per number | `O(k / log k)` | `O(1)` | ~35 years, TLE |
| Peel blocks | `O(log k)` | `O(1)` | ≤ 17 steps, AC |

Total across all queries: `q · 17 ≤ 1.7 × 10⁴` iterations. The program
is bounded by JVM startup, not by the algorithm.

---

## 7. Gotchas

- **The `d = 18` block size overflows `long`.** `9 · 10¹⁷ · 18 =
  1.62 × 10¹⁹`, while `Long.MAX_VALUE` is `9 223 372 036 854 775 807
  ≈ 9.22 × 10¹⁸`. Computing it silently wraps negative and the loop
  exits with garbage. The `d < 18` guard prevents the multiplication
  ever being evaluated — and the cumulative table in §4 proves the
  guard is never actually needed for `k ≤ 10¹⁸`, so it costs nothing.
- **`k` is 1-indexed; array and string indices are 0-indexed.** Both
  `(k - 1) / d` and `(k - 1) % d` need that `- 1`. Dropping it gives
  the right answer whenever `k` is a multiple of `d` and the wrong one
  otherwise — the kind of bug that survives the sample.
- **Parse `k` with `Long.parseLong`, never `Integer.parseInt`.** The
  latter throws on `10¹⁸`; a hand-rolled `nextInt` is worse, silently
  truncating to a small number and printing a plausible wrong digit.
  Trap 3 in 00-Java-Toolkit.md.
- **`count` and `start` must both be `long`.** At `d = 17` they are
  `9 × 10¹⁶` and `10¹⁶`; an `int` overflows at `d = 10`.
- **`Long.toString` per query is fine at `q ≤ 1000`, not at
  `q = 10⁶`.** If the bound ever grows, replace it with a division
  loop: divide `num` by `10^(d-1-idx)` and take `% 10`. Know that the
  allocation is a deliberate readability trade, not an oversight.
- **Verify against the brute force, not against the sample.** The
  three sample values all land in the first two blocks and would not
  catch a bug in the `start *= 10` line.

---

## 8. Interview angle

- **The probe is whether the bound changes your plan before you
  write code.** Seeing `10¹⁸` and immediately saying "so this is
  `O(log k)` arithmetic, there is no array" is the senior answer. The
  junior answer starts typing a `StringBuilder`.
- **The follow-up is always the off-by-one.** Expect "walk me through
  `k = 10` and `k = 11`". Have them ready: `k = 10` is the `1` of
  `10`, `k = 11` is the `0` of `10`. If your `- 1` is misplaced these
  two disagree.
- **The generalisation is base `b`.** The block sizes become
  `(b−1) · b^(d-1) · d` and everything else is unchanged. They ask
  this to check whether you derived the formula or memorised it.
- **The inverse question is the real interview.** "Given a number `x`,
  at which position does it start?" — that is the prefix sum of the
  same block table, and it is what you would actually need to binary
  search this problem if the blocks were irregular.
- **Transfers to** LeetCode 400 (Nth Digit — the same problem), 233
  (Number of Digit One) and 902 (Numbers At Most N Given Digit Set):
  the whole "digit DP / digit counting" family starts with this block
  decomposition.
