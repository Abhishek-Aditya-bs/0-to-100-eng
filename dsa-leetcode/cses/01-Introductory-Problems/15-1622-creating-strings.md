# 15. Creating Strings

> **CSES 1622** · [Task page](https://cses.fi/problemset/task/1622)
> **Difficulty** ★★☆☆☆ · **Pattern** Backtracking with duplicate pruning
> **LeetCode cousin** Permutations II — LC 47
> **Harness** BufferedReader is fine

## 1. The problem

Given a short string, print every **distinct** rearrangement of its
characters, in alphabetical order. Repeated letters must not produce
repeated outputs.

**Input.** One line: a string of length `n` over `a`–`z`.

**Output.** First `k`, the number of distinct rearrangements. Then `k`
lines, the rearrangements in alphabetical order.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 8` |
| `k` | at most `8! = 40 320` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
aabac

Output:
20
aaabc
aaacb
aabac
aabca
aacab
aacba
abaac
abaca
abcaa
acaab
acaba
acbaa
baaac
baaca
bacaa
bcaaa
caaab
caaba
cabaa
cbaaa
```

The input holds `a×3, b×1, c×1`. Treating the three `a`s as
interchangeable, the count is `5! / 3! = 120 / 6 = 20`, matching the
first output line.

## 2. What is really being asked

**Two requirements are bolted onto plain permutation generation:**
distinctness and sorted order. Either alone is easy; together they are
the problem.

**Distinctness is a multiset question.** `5! = 120` orderings of five
positions exist, but swapping two `a`s gives the same *string*: the
`3!` orderings of the three `a`s collapse to one output, so the true
count is the multinomial `n! / Π cnt[c]!`.

**Sorted order is free if you set it up right.** Backtracking that
tries candidates in ascending order emits results lexicographically —
the tree is explored left to right, and left-to-right in a sorted tree
*is* alphabetical. Sort once at the start and never sort again.

**The real content is one line of pruning:** how to skip duplicate
branches without keeping a set of everything already printed. That
rule is the transferable idea here, and it is what LC 47 tests.

## 3. Brute force

**The honest first idea, and it passes.** Generate all `n!` index
permutations, turn each into a string, insert into a `TreeSet<String>`
to deduplicate and sort, then print the set.

**Cost.** Time `O(n! · n log(n!))`, space `O(n! · n)`.

```
n = 8  ⇒  8! = 40 320 permutations, each 8 chars
          TreeSet inserts: 40 320 · log₂(40 320) · 8 ≈ 5·10⁶ ops
Java does ~10⁷ ops/s with boxing and String compares
          ⇒ ~0.5 s  ⇒  accepted, with no margin
```

**Say this out loud: on `n ≤ 8` the brute force is a correct
solution**, not a strawman. It costs 40 320 `String` objects, `TreeSet`
node overhead and `n log n!` comparisons — none of which the pruned
version pays.

**A genuinely bad version.** Enumerate all `nⁿ` strings over the
letters present and keep the anagrams:

```
8⁸ = 16 777 216 candidates × an 8-char check = 1.3·10⁸ ops
Java does ~10⁸ simple ops/s ⇒ ~1.3 s ⇒ TLE (limit 1.00 s)
```

## 4. Optimal approach

**Sort the characters once.** After `Arrays.sort` equal letters are
adjacent, which is what makes the following rule expressible.

```
at each depth, scan candidate indices i = 0 … n−1:
    if used[i]              → skip (already placed)
    if c[i] == c[i−1]
       and !used[i−1]       → skip (duplicate branch)
    otherwise place c[i] and recurse
```

**Read it as:** within a run of identical letters you may only consume
them **left to right** — the second `a` is unusable until the first is
placed.

- `c[]` — the sorted character array
- `used[i]` — is index `i` already placed at a shallower depth

**Why that is exactly right.** Each distinct output corresponds to
many index-assignments differing only in which identical letter went
where. The rule elects one canonical assignment — equal letters used in
index order — and prunes the rest. Nothing distinct is lost: any
arrangement relabels into canonical form.

**Recursion tree for `aab` (sorted: `a₀ a₁ b₂`):**

```
                        [ _ _ _ ]
         ┌──────────────────┼───────────────────┐
      take a₀            take a₁              take b₂
         │              ✗ PRUNED                 │
         │           (a₀ still free)             │
    ┌────┴────┐                              ┌───┴───┐
 take a₁   take b₂                        take a₀  take a₁
    │         │                               │     ✗ PRUNED
 take b₂   take a₁                         take a₁
    │         │                               │
  "aab"     "aba"                           "baa"
```

Three leaves, three distinct strings, alphabetical because every
fan-out is scanned in sorted index order. Without the rule the tree
has `3! = 6` leaves and prints each string twice.

**The steps.**

1. Read the line, `Arrays.sort` the char array.
2. Backtrack over depths `0 … n−1`, applying the two skip rules.
3. At depth `n`, bump the counter and append the buffer plus a
   newline to one `StringBuilder`.
4. Print the counter, then the builder.

**Invariant.** At depth `d`, `cur[0…d−1]` is lexicographically no
smaller than every prefix already emitted, so the next character
chosen is the smallest legal one not yet tried at this depth.

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Arrays;

public class Main {

    static char[] c, cur;
    static boolean[] used;
    static StringBuilder sb = new StringBuilder();
    static int n, count = 0;

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        c = br.readLine().trim().toCharArray();
        Arrays.sort(c);          // makes output alphabetical
        n = c.length;
        used = new boolean[n];
        cur = new char[n];

        build(0);
        System.out.print(count + "\n" + sb);
    }

    static void build(int d) {
        if (d == n) {
            count++;
            sb.append(cur).append('\n');   // char[] overload
            return;
        }
        for (int i = 0; i < n; i++) {
            if (used[i]) continue;
            // equal letters must be consumed left to right
            if (i > 0 && c[i] == c[i - 1] && !used[i - 1]) continue;
            used[i] = true;
            cur[d] = c[i];
            build(d + 1);
            used[i] = false;
        }
    }
}
```

No `Set`, no `List<String>`, no sort of the results — one `char[n]`
buffer reused across the search, one `StringBuilder` for output.

## 6. Complexity

| Approach | Time | Space | Verdict at n = 8 |
|---|---|---|---|
| All `nⁿ` strings, filter | `O(nⁿ · n)` | `O(n)` | ~1.3 s, TLE |
| All `n!` perms + TreeSet | `O(n! · n log n!)` | `O(n! · n)` | Passes, tight |
| Pruned backtracking | `O(k · n)` | `O(n)` + output | ~3·10⁵ ops |

`k` is the number of distinct results, so `O(k · n)` is output-optimal.

## 7. Gotchas

- **`sb.append(cur.toString())` prints `[C@1b6d3586`.** `char[]` does
  not override `toString`. Use `sb.append(cur)` — `StringBuilder` has
  a dedicated `char[]` overload — or `new String(cur)`.
- **The pruning condition is `!used[i-1]`, not `used[i-1]`.** Flipped,
  it still runs and still prints something — it silently emits only a
  fraction of the answers. Test with `aab` and count three lines.
- **You must print `k` before the strings.** `k` is only known after
  the search, so buffer the output (as here) or compute the
  multinomial up front.
- **`Arrays.sort` is mandatory even if the input looks sorted.** The
  rule assumes equal characters are adjacent; on `aba` unsorted it
  prunes nothing and emits duplicates.
- **All characters identical (`aaaaaaaa`) gives `k = 1`.** The best
  edge test there is: the pruning rule must collapse `8!` branches
  down to a single leaf, and `n = 1` must print `1` then one line.

## 8. Interview angle

- **What is probed:** the duplicate-skipping rule, and whether you can
  *justify* it rather than recite it. "Equal elements may only be used
  in index order, which elects one canonical assignment per distinct
  string" is the sentence that gets the tick.
- **The follow-up:** "do it without the `used[]` array." The
  swap-based variant (`swap(i, d)`, recurse, swap back) is the classic
  alternative — but it does **not** produce sorted output and needs a
  per-level seen-set to dedup. Knowing why is a real distinction.
- **The second follow-up:** "print only the `m`-th permutation, `m` up
  to `10¹⁸`." Generation is hopeless; use the factorial number system,
  picking each character by dividing `m` by the permutation count of
  the remaining multiset. Same combinatorics, `O(n²)`.
- **Transfers to:** LC 46 (Permutations), LC 47 (Permutations II —
  literally this rule), LC 31 (Next Permutation) and LC 60
  (Permutation Sequence, which is the `m`-th follow-up above).
