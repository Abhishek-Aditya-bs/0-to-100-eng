# 04. Permuted Binary Strings

> **CSES 3228** · [Task page](https://cses.fi/problemset/task/3228)
> **Difficulty** ★★★☆☆ · **Pattern** Parallel binary encoding of indices
> **LeetCode cousin** none — pure CP (closest: Poor Pigs, LC 458)
> **Harness** BufferedReader + flush every line — never the FastIO buffer

## 1. The problem

A grader holds a hidden permutation `a₁ … aₙ` of `1 … n`. You send a
binary string `b₁b₂…bₙ` and it returns `b_{a₁} b_{a₂} … b_{aₙ}` — your
string with its characters shuffled by the hidden permutation. Recover
the permutation using at most 10 such strings.

**Input** — `n` on the first line, then one reply per question.

**Output** — lines of one of two shapes:

- `? b₁b₂…bₙ` with every `bᵢ ∈ {0,1}` — grader returns the permuted
  string
- `! a₁ a₂ … aₙ` — the recovered permutation. Terminate after it.

| Constraint | Value |
|---|---|
| Length | `1 ≤ n ≤ 1000` |
| Questions of type `?` | at most **10** |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example** (official sample):

```
3
? 100
100
? 010
001
? 001
010
! 1 3 2
```

The hidden permutation is `[1, 3, 2]`. For `b = 010` the reply is
`b_{a₁}b_{a₂}b_{a₃} = b₁b₃b₂ = 0,0,1 = 001` — the `1` that sat at index
2 comes back at output position 3, because `a₃ = 2`.

## 2. What is really being asked

**Every output position is asking its own private question.** Reply
character `i` is `b_{a_i}` — it is the bit you placed at index `a_i`.
So one query hands *every* position `i` one bit of information about
the single unknown number `a_i`, all `n` of them at once, for the price
of one question.

**That turns the problem into an encoding problem.** Give index `p` a
`q`-bit codeword; query `t` is "the `t`-th bit of every index's
codeword". After `q` queries, position `i` has read off the full
codeword of `a_i`. If all `n` codewords are distinct, you decode. The
obvious distinct codewords are the binary numerals themselves.

**And the budget is exactly the information-theoretic floor.**
`⌈log₂ 1000⌉ = 10`. There is no clever scheme that does it in 9 — the
proof is in section 4 — so the intended solution is the *only*
solution, which is unusually satisfying for an interactive problem.

**The same idea as the pig/wine-bottle puzzle:** `q` yes-or-no testers
can distinguish `2ᑫ` bottles because each bottle gets a distinct subset
of testers. Here each index gets a distinct subset of queries in which
it carries a `1`.

## 3. Brute force

**The honest first idea** — and it is literally what the official
sample does. Send the indicator string for index `p`: all zeros except
a single `1` at position `p`. The reply has its `1` at the position `i`
with `a_i = p`. Repeat for `p = 1 … n` and you have read the whole
permutation.

**Cost.** `n` queries, `O(n²)` characters of traffic.

```
n = 1000  ⇒  1000 questions
budget         =   10 questions
over budget by 100 ×   ⇒  rejected
```

**Read it as:** one probe per index is the unary encoding of an index,
and unary is exponentially worse than binary — `n` codewords of length
`n` instead of `n` codewords of length `log₂ n`. Naming that gap out
loud is the whole solve.

**A near-miss worth naming.** You can save one query at the end: after
`n−1` indicator probes the last index is forced. That is `999` instead
of `1000` — proof that constant-shaving is the wrong axis entirely.

## 4. Optimal approach

Write each index in binary and send one **bit-plane** per query.

```
n = 5.  Encode index p as the number (p - 1), 3 bits wide:

  index p     :   1     2     3     4     5
  p - 1       :  000   001   010   011   100
                  │     │     │     │     │
  bit 0 of p-1 :   0     1     0     1     0   -> "? 01010"
  bit 1 of p-1 :   0     0     1     1     0   -> "? 00110"
  bit 2 of p-1 :   0     0     0     0     1   -> "? 00001"

Reply t, character i  =  bit t of (a_i - 1).
Stack the three replies column-wise under position i and you have
read a_i - 1 in binary, LSB first.
```

Worked on the real sample, `n = 3`, hidden `a = [1, 3, 2]`, `2` bits:

```
  query bit 0 : indices 1,2,3 -> p-1 = 0,1,2 -> bits 0,1,0 -> "? 010"
      reply    = b_{a1} b_{a2} b_{a3} = b1 b3 b2 = 0 0 1 = "001"
  query bit 1 : p-1 bits 0,0,1                        -> "? 001"
      reply    = b1 b3 b2 = 0 1 0 = "010"

  position i      :   1     2     3
  bit 0 from reply:   0     0     1
  bit 1 from reply:   0     1     0
  a_i - 1         :   0     2     1
  a_i             :   1     3     2      <- correct, in 2 questions
```

1. Read `n`. Let `q` be the smallest integer with `2ᑫ ≥ n`.
2. For `t = 0 … q−1`: build the string whose `p`-th character is bit
   `t` of `p − 1`, send it, and OR bit `t` into `val[i]` wherever the
   reply has a `1`.
3. Answer `a_i = val[i] + 1`.

**Invariant.** After `t` queries, `val[i]` holds the low `t` bits of
`a_i − 1`, for every `i` simultaneously.

**The lower bound — why 9 queries cannot work.** Let `σ(p)` be the
column of bits index `p` received across the whole run. If two indices
`p ≠ p'` share a column, let `τ` be the transposition swapping them.
The permutation `a'ᵢ = τ(aᵢ)` produces *identical* replies at every
step, hence the same queries and the same transcript, so no program can
tell `a` from `a'`. Therefore all `n` columns must differ, which forces

```
2ᑫ ≥ n      ⇒   q ≥ ⌈log₂ n⌉ = 10   for n = 1000
```

**Read it as:** ten questions is not a generous budget the setter
chose — it is the exact number of bits needed to name one index out of
a thousand, and no adaptive trickery beats it.

- `q` — number of queries, equal to the codeword length in bits
- `σ(p)` — the `q`-bit column of index `p`, its codeword
- `τ` — a transposition, the swap of two indices

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class Main {

    static BufferedReader in = new BufferedReader(
            new InputStreamReader(System.in));

    public static void main(String[] args) throws IOException {
        int n = Integer.parseInt(in.readLine().trim());
        int bits = 0;
        while ((1 << bits) < n) bits++;     // ceil(log2 n) <= 10
        int[] val = new int[n];             // val[i] = a_(i+1) - 1
        char[] q = new char[n];
        for (int b = 0; b < bits; b++) {
            for (int p = 0; p < n; p++)     // bit b of the index p
                q[p] = (char) ('0' + ((p >> b) & 1));
            System.out.println("? " + new String(q));
            System.out.flush();             // omit -> idle limit
            String r = in.readLine().trim();
            for (int i = 0; i < n; i++)
                if (r.charAt(i) == '1') val[i] |= 1 << b;
        }
        StringBuilder sb = new StringBuilder("!");
        for (int i = 0; i < n; i++) sb.append(' ').append(val[i] + 1);
        System.out.println(sb);
        System.out.flush();
    }
}
```

**How this was verified.** No sample diff is possible, so a local
interactor plays the grader: it holds a permutation, checks that every
query is exactly `n` characters of `0`/`1`, replies with
`b_{a₁}…b_{aₙ}`, and aborts on question 11. 52 cases — the official
sample, `n = 1`, and `n ∈ {2,3,4,5,7,8,9,15,16,17,511,512,513,999,
1000}` shuffled, identity and reversed, plus five random `n = 1000`
runs. All 52 exact; worst case **10** questions, which is the cap and
also the proven minimum. On the sample it answers `! 1 3 2` in 2
questions instead of the sample's 3.

## 6. Complexity

| Approach | Queries at n=1000 | Space | Verdict |
|---|---|---|---|
| Indicator per index (unary) | 1000 | `O(n)` | 100× over budget |
| Same, skip the last | 999 | `O(n)` | 100× over budget |
| **Bit-planes (binary)** | **⌈log₂ n⌉ = 10** | `O(n)` | accepted, provably optimal |

Compute cost is `O(n log n)` character writes — about 10⁴ characters
total, nowhere near the 1.00 s limit. Only the query cap matters.

## 7. Gotchas

- **Encode `p − 1`, not `p`.** With `p ∈ [1, n]` and `n = 1000` you
  would need to represent 1000, which still fits in 10 bits — but the
  habit breaks the moment `n` is a power of two, and `p − 1 ∈ [0, n−1]`
  is always exactly `⌈log₂ n⌉` bits.
- **The reply is indexed by output position, not by index.** `r[i] = 1`
  means *`a_i` had a 1*, so the bit belongs to `val[i]`. Writing
  `val[p] |= …` instead of `val[i] |= …` inverts the permutation and
  produces a plausible-looking wrong answer.
- **Answer the permutation, not its inverse.** If your output ever
  looks "reversed", you have computed `a⁻¹`. Test on the sample: the
  correct answer is `1 3 2`, and `a⁻¹` for that permutation is
  `1 3 2` as well — so use a non-involution such as `[2, 3, 1]` to
  catch it.
- **`n = 1` must ask zero questions** and print `! 1`. The loop
  `while ((1 << bits) < n)` gives `bits = 0` for free; a hardcoded 10
  wastes queries and, worse, asks about a string of length 1 ten times.
- **Build the query string once.** A `char[]` plus one `println` is
  right; `n` separate `print` calls is `n` syscalls and, with a flush
  in the wrong place, a deadlock.
- **Never `FastIO`.** The toolkit's `StringBuilder` harness
  (`00-Java-Toolkit.md` §3) writes once at exit and the grader never
  hears the first question.

## 8. Interview angle

- **The probe** is whether you see that one query serves all `n`
  positions in parallel. Candidates who see "I get one bit per query"
  are stuck at `n` queries; candidates who see "I get one bit per
  position per query" finish in `log n`.
- **The follow-up you should pre-empt** is the lower bound. Being able
  to say "two indices with the same column are indistinguishable, so
  `2ᑫ ≥ n`" turns a solved problem into a proven-optimal one, and that
  is the difference between a senior and a mid-level answer.
- **The harder follow-up** is a non-binary alphabet: with `m` symbols
  per character you need `⌈log_m n⌉` queries — the identical counting
  argument, which is how you show you understood it rather than
  memorised it.
- **Transfers to** LC 458 Poor Pigs (identical counting argument),
  group-testing and Bloom-filter sizing, and any "identify `n` things
  with `k` parallel yes/no tests" systems question — pooled testing is
  this exact problem wearing a lab coat.
