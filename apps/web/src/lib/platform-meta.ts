export const platformMeta = {
  github: { name: "GitHub", color: "slate", mark: "code" },
  leetcode: { name: "LeetCode", color: "orange", mark: "code" },
  codeforces: { name: "Codeforces", color: "blue", mark: "chart" },
  codechef: { name: "CodeChef", color: "brown", mark: "chef" },
  gfg: { name: "GeeksforGeeks", color: "green", mark: "braces" },
  hackerrank: { name: "HackerRank", color: "emerald", mark: "hexagon" },
  aws: { name: "AWS Skill Builder", color: "orange", mark: "code" },
  google: { name: "Google Skills", color: "blue", mark: "code" },
} as const;

export const registrationPlatforms = [
  "leetcode", "codeforces", "codechef", "gfg", "aws", "google",
] as const;
