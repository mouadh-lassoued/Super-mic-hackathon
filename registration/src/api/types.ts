export type MemberInput = {
  fullName: string
  email: string
  university?: string | null
}

export type RegisterTeamRequest = {
  name: string
  members: MemberInput[]
}

export type RegistrationResponse = {
  teamId: string
  memberCount: number
  message: string
}
