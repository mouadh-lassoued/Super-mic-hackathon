import type { ParticipantMeResponse } from '../api/types'
import { ROOM_LABELS } from './rooms'
import type { Room } from './rooms'

type Props = {
  me: ParticipantMeResponse
  selected: Room
  onSelect: (room: Room) => void
}

export default function RoomNav({ me, selected, onSelect }: Props) {
  const rooms: Room[] = ['REGISTER', 'PROBLEM', 'IDEATE_BUILD', 'PITCH']
  return (
    <nav className="room-nav" aria-label="Rooms">
      {rooms.map((room) => {
        const unlocked = room === 'REGISTER' || me.phases[room].unlocked
        return (
          <button
            key={room}
            type="button"
            className={`room-pill${selected === room ? ' selected' : ''}${unlocked ? '' : ' locked'}`}
            onClick={() => onSelect(room)}
            aria-current={selected === room ? 'page' : undefined}
          >
            {ROOM_LABELS[room]}
            {!unlocked && <span aria-hidden="true"> 🔒</span>}
          </button>
        )
      })}
    </nav>
  )
}
