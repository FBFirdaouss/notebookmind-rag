export function LogoMark({ size = 28 }) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 64 64"
      aria-hidden="true"
      className="logo-mark"
    >
      <rect width="64" height="64" rx="15" fill="currentColor" opacity="0.12" />
      <path
        d="M18 20h12c4 0 7 3 7 7v20H25c-4 0-7-3-7-7V20z"
        fill="currentColor"
      />
      <path
        d="M46 20H34c-4 0-7 3-7 7v20h12c4 0 7-3 7-7V20z"
        fill="currentColor"
        opacity="0.55"
      />
      <circle cx="46" cy="46" r="7" fill="#f0b429" />
    </svg>
  )
}
