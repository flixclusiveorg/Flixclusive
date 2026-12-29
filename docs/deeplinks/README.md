# Deep links

| Link | Opens |
| --- | --- |
| `flixclusive://media/movie/{providerId}/{mediaId}?title={title}` | Movie details |
| `flixclusive://media/show/{providerId}/{mediaId}?title={title}` | Show details |
| `flixclusive://media/show/{providerId}/{mediaId}/{season}?title={title}` | Show details at a season |
| `flixclusive://play/movie/{providerId}/{mediaId}?title={title}` | Movie details with the links sheet |
| `flixclusive://play/show/{providerId}/{mediaId}?title={title}` | Show details with the links sheet |
| `flixclusive://play/show/{providerId}/{mediaId}/{season}/{episode}?title={title}` | Show details with the links sheet for an episode |
| `flixclusive://provider/{providerId}/settings` | Settings of an installed provider |
| `flixclusive://provider/add?repository={url}&id={providerId}` | Add provider screen with the provider's details |
| `flixclusive://repository/add?url={url}` | Add provider screen filtered to the repository |
| `flixclusive://search?q={query}` | Search tab, `q` is optional |
| `flixclusive://home` | Home tab |
| `flixclusive://library` | Library tab |
| `flixclusive://downloads` | Download settings |
| `flixclusive://settings` | Settings tab |

## Good to know

- **Encoding:** percent-encode every value, including ids and repository URLs. A space is `%20`; `+` stays a literal plus.
- **Title:** `title` is required when the provider has metadata turned off, so always include it if you can.
- **Installed providers:** `media`, `play` and `provider/{providerId}/settings` links only work if the provider is installed for the current profile.
- **Seasons and episodes:** both must be whole numbers. Season `0` is valid.
- **Repositories:** only GitHub URLs are accepted. The user has to confirm before a new repository is added, and no link installs a provider.
- **Timing:** a link waits until the user is signed in to a profile and providers are loaded. A newer link replaces the one waiting.
- **Invalid links:** unknown or malformed links, and links over 4096 characters, show a toast. Unknown query parameters are ignored.

## Testing

```sh
adb shell "am start -a android.intent.action.VIEW -d 'flixclusive://search?q=the%20matrix'"
```

Every build type handles the same scheme. If more than one is installed, add `-p <applicationId>` to choose one.
