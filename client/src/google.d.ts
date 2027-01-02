interface GoogleCredentialResponse {
  credential?: string
}

interface GoogleIdentityApi {
  initialize(options: {
    client_id: string
    callback: (response: GoogleCredentialResponse) => void
  }): void
  renderButton(
    parent: HTMLElement,
    options: { theme: string; size: string; text: string; shape: string },
  ): void
  disableAutoSelect(): void
}

interface Window {
  google?: {
    accounts: {
      id: GoogleIdentityApi
    }
  }
}
