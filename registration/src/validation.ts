export type MemberDraft = {
  fullName: string
  email: string
  university: string
}

export type RegistrationDraft = {
  name: string
  members: MemberDraft[]
}

export const MIN_MEMBERS = 3
export const MAX_MEMBERS = 5

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

export function validateRegistration(draft: RegistrationDraft): Record<string, string> {
  const errors: Record<string, string> = {}
  const name = draft.name.trim()
  if (!name) {
    errors.name = 'Team name is required'
  } else if (name.length > 120) {
    errors.name = 'Team name must be at most 120 characters'
  }

  if (draft.members.length < MIN_MEMBERS || draft.members.length > MAX_MEMBERS) {
    errors.members = `A team must contain between ${MIN_MEMBERS} and ${MAX_MEMBERS} members`
  }

  const seenEmails = new Set<string>()
  draft.members.forEach((member, index) => {
    const fullName = member.fullName.trim()
    if (!fullName) {
      errors[`member.${index}.fullName`] = 'Full name is required'
    } else if (fullName.length > 200) {
      errors[`member.${index}.fullName`] = 'Full name must be at most 200 characters'
    }

    const email = member.email.trim().toLowerCase()
    if (!email) {
      errors[`member.${index}.email`] = 'Email is required'
    } else if (email.length > 320 || !EMAIL_PATTERN.test(email)) {
      errors[`member.${index}.email`] = 'Enter a valid email address'
    } else if (seenEmails.has(email)) {
      errors[`member.${index}.email`] = 'Each member must have a unique email address'
    } else {
      seenEmails.add(email)
    }

    if (member.university.trim().length > 200) {
      errors[`member.${index}.university`] = 'University must be at most 200 characters'
    }
  })

  return errors
}

export function toRequest(draft: RegistrationDraft) {
  return {
    name: draft.name.trim(),
    members: draft.members.map((member) => ({
      fullName: member.fullName.trim(),
      email: member.email.trim().toLowerCase(),
      university: member.university.trim() || null,
    })),
  }
}
