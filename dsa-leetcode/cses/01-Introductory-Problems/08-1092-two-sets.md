# 08. Two Sets

> **CSES 1092** · [Task page](https://cses.fi/problemset/task/1092)
> **Difficulty** ★★★☆☆ · **Pattern** Parity test plus block construction
> **LeetCode cousin** Partition Equal Subset Sum (LC 416) — the same
> question without the `1 … n` structure, and it is NP-hard there
> **Harness** BufferedReader is fine — but the 10⁶-number output must
> go through one StringBuilder

---

## 1. The problem

Split the numbers `1, 2, …, n` into two sets whose sums are equal.
Print `YES` and the two sets if it can be done, `NO` otherwise. Each
set is printed as its size on one line, then its elements on the next.

**Input.** One line: the integer `n`.

**Output.** `NO`, or `YES` followed by the two sets in the format
above. Any valid split is accepted.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁶` |
| Answers accepted | any valid split |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input     Input
7         6

Output    Output
YES       NO
4
1 2 4 7
3
3 5 6
```

For `n = 7` the total is `28`, so each side must reach `14`:
`1+2+4+7 = 14` and `3+5+6 = 14`. For `n = 6` the total is `21`, an odd
number, so no split can exist.

---

## 2. What is really being asked

**Two questions, two tools.** *Can* it be done is arithmetic; *how*
is a construction. Mixing them up sends you into a search you cannot
afford — and with `n = 10⁶`, the construction must be `O(n)`.

**Feasibility is pure parity.** The two halves must each sum to
`S / 2` where `S = n(n+1)/2`, so a split exists only if `S` is even.
That condition is necessary before you write a line of code, and
section 4 shows it is also sufficient.

**This is subset-sum wearing a disguise — and the disguise is the
point.** Deciding whether an arbitrary multiset splits into two equal
halves is NP-hard. Here the multiset is `1 … n`: consecutive integers
with no gaps, which is exactly the structure that makes a greedy or
block construction work. Recognising *why* the general hardness does
not apply is the senior-level observation in this problem.

---

## 3. Brute force

**The honest first idea.** Treat it as subset sum: decide for each
number whether it goes left or right, and check whether some choice
hits `S / 2`.

**Cost.** Enumerating subsets is `O(2ⁿ)`, which at `n = 10⁶` is not a
number worth writing. The standard improvement is the subset-sum DP
over reachable totals, and it is also hopeless here:

```
S      = n(n+1)/2 ≈ 5·10¹¹        (n = 10⁶)
target = S/2      ≈ 2.5·10¹¹
DP work   = O(n · target) = 10⁶ × 2.5·10¹¹ = 2.5·10¹⁷ cells
DP memory = target bits ≈ 2.5·10¹¹ bits ≈ 31 GB
```

**Read it as:** the pseudo-polynomial DP is polynomial in the *value*
of the target, and the target here is `2.5·10¹¹` — so the table cannot
be stored, let alone filled, against 512 MB and one second.

- `S` — the total `1 + 2 + … + n`, the Gauss sum from file 02
- "pseudo-polynomial" — fast when the numbers are small, useless when
  they are large, which is why LC 416 caps the array sum

**What survives.** Nothing from the search family — the problem has
to collapse to a parity test plus a printing rule.

---

## 4. Optimal approach

**Step 1 — when is it possible?** Compute `S = n(n+1)/2` for the first
few `n` and look at the parity:

| `n` | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 |
|---|---|---|---|---|---|---|---|---|
| `S` | 1 | 3 | 6 | 10 | 15 | 21 | 28 | 36 |
| parity | odd | odd | **ev** | **ev** | odd | odd | **ev** | **ev** |

The parity of `S` repeats with period `4`, even exactly when
`n mod 4 ∈ {0, 3}`. That matches the samples: `n = 7` is `3 mod 4`
(possible), `n = 6` is `2 mod 4` (impossible).

```
n ≡ 0 (mod 4):  S = (n/2)·(n+1),  n/2 even  ⇒  S even
n ≡ 3 (mod 4):  S = n·((n+1)/2),  (n+1)/2 even ⇒ S even
n ≡ 1, 2       :                              ⇒  S odd
```

**Read it as:** exactly one of `n` and `n + 1` is even and gets halved;
the halved factor is itself even only when `n` is `0` or `3` mod `4`,
and that is the only way the product can come out even.

**Step 2 — build the split.** Four consecutive integers always split
themselves evenly: the outer pair and the inner pair have the same sum.

```
 n = 8, blocks of four
 ┌──────────────┬──────────────┐
 │  1  2  3  4  │  5  6  7  8  │
 └──────────────┴──────────────┘
    A  B  B  A     A  B  B  A      A takes the ends,
                                   B takes the middle
 check:  1 + 4 = 5 = 2 + 3
         5 + 8 = 13 = 6 + 7
```

**Read it as:** for any block `a, a+1, a+2, a+3`, the outer pair sums
to `2a + 3` and so does the inner pair, so every block contributes
equally to both sides and the whole board stays balanced.

- this needs the integers to be *consecutive*, which is precisely the
  structure a general subset-sum instance does not have

**Step 3 — the two cases.**

```
n ≡ 0 (mod 4):  the whole range 1..n is n/4 blocks of four.
n ≡ 3 (mod 4):  peel off  {1, 2} | {3}   — both sides sum to 3 —
                and 4..n is (n-3)/4 blocks of four.
```

**Read it as:** when `n` is `3 mod 4` the first three numbers form
their own balanced group, and what remains is a multiple of four, so
the block rule finishes the job.

Trace `n = 7`: peel `{1,2} | {3}`, then the block `4,5,6,7` gives
`{4,7} | {5,6}`. Sets are `{1,2,4,7}` and `{3,5,6}`, sums `14` and
`14` — the sample output exactly.

**Invariant.** After each group is assigned (the peeled triple, then
every block of four), the two running sums are equal — so the split is
balanced at every prefix, not merely at the end.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class Main {

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        int n = Integer.parseInt(br.readLine().trim());

        int r = n % 4;                  // sum is even iff r is 0 or 3
        if (r == 1 || r == 2) {
            System.out.println("NO");
            return;
        }

        int start = (r == 0) ? 1 : 4;   // r == 3: peel 1,2 | 3 first
        int blocks = (n - start + 1) / 4;
        int sizeA = blocks * 2 + (r == 3 ? 2 : 0);
        int sizeB = blocks * 2 + (r == 3 ? 1 : 0);

        // ~9 chars per number is enough for values up to 10^6
        StringBuilder sb = new StringBuilder(9 * n + 32);
        sb.append("YES\n").append(sizeA).append('\n');
        if (r == 3) sb.append("1 2 ");
        for (int a = start; a <= n; a += 4) {
            sb.append(a).append(' ').append(a + 3).append(' ');
        }
        sb.setCharAt(sb.length() - 1, '\n');   // drop trailing space

        sb.append(sizeB).append('\n');
        if (r == 3) sb.append("3 ");
        for (int a = start; a <= n; a += 4) {
            sb.append(a + 1).append(' ').append(a + 2).append(' ');
        }
        sb.setCharAt(sb.length() - 1, '\n');

        System.out.print(sb);           // one write for ~8 MB
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Enumerate subsets | `O(2ⁿ)` | `O(n)` | Absurd |
| Subset-sum DP | `O(n·S)` | `O(S)` bits | 31 GB, cannot run |
| Parity + blocks | `O(n)` | `O(n)` output | **Accepted**, ~80 ms |

`S ≈ 5·10¹¹` is the total sum, not a function of `n` alone — which is
why the DP is pseudo-polynomial and not usable.

---

## 7. Gotchas

- **Do not compute `S` in an `int`.** `n(n+1)/2` reaches `5·10¹¹` at
  `n = 10⁶`, 230× past `Integer.MAX_VALUE`. Better still: never
  compute `S` — the answer depends only on `n % 4`.
- **`n = 1` and `n = 2` print `NO`.** Both give an odd total. A guard
  that only rejects odd `n` gets `n = 2` wrong.
- **The size line is mandatory** and precedes each set; `YES` and
  `NO` are uppercase, alone on their line. A perfect split in the
  wrong format is still a wrong answer.
- **Never collect into `ArrayList<Integer>`.** A million boxed
  `Integer`s is ~20 MB of objects plus GC pressure for data you only
  stream out once — toolkit traps 6 and 7.
- **Preallocate the builder** to about `9n` characters. Growing from
  16 chars to 8 MB copies the buffer roughly twenty times.
- **Any valid split is accepted**, so check your output with a
  property test — sizes match the counts, the union is `1 … n`, the
  two sums are equal — not with a diff against the sample.

---

## 8. Interview angle

- **What the interviewer probes.** Whether you separate feasibility
  from construction. Stating "a split needs an even total, and
  `n(n+1)/2` is even exactly when `n ≡ 0` or `3 (mod 4)`" before
  building anything is the same move as checking degree parity before
  hunting for an Eulerian circuit.
- **The follow-up they ask next.** "Same question for an arbitrary
  array." Now it is genuinely subset sum: LC 416, `O(n · sum)` DP with
  a `boolean[]` or a `long[]` bitset, and NP-hard in general. Being
  able to say *which structural fact* you were exploiting — the
  integers were consecutive — is the answer they want.
- **The harder follow-up.** "Split into `k` equal-sum sets." `k` must
  divide `S`; for `1 … n` the block trick generalises (`2k`
  consecutive numbers split into `k` balanced pairs).
- **Where the pattern transfers.** LC 416, LC 698, LC 2035, and every
  problem whose first move is a parity or divisibility argument that
  eliminates the search entirely.
