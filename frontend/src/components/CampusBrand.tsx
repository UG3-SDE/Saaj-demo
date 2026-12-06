import { Link } from 'react-router-dom'

export default function CampusBrand() {
  return (
    <Link
      to="/"
      className="group flex items-center gap-2.5 rounded-full py-1 pl-1 pr-2.5 transition-opacity hover:opacity-95 focus-visible:outline-white"
      aria-label="UKHConnect Home"
    >
      <div className="flex h-7.5 w-7.5 items-center justify-center rounded-full bg-white/95 p-1 shadow-2xs ring-1 ring-black/5 transition-transform duration-300 group-hover:scale-[1.03]">
        <img
          src="/ukh-logo.png"
          alt="University of Kurdistan Hewlêr Emblem"
          className="h-full w-auto object-contain"
        />
      </div>
      <span className="text-spatial text-sm font-semibold tracking-[-0.015em] text-white sm:text-[15px]">
        UKHConnect
      </span>
    </Link>
  )
}
