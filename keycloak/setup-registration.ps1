<#
 Applique sur un realm Keycloak EXISTANT les reglages de KEYCLOAK-2FA.md (section « Mise en place »).
 Pourquoi : --import-realm ne lit realm-export.json qu'a la creation du realm ; un realm deja cree ne
 recoit donc ni le nouveau nom, ni l'inscription progressive. Ce script les applique par l'API d'administration,
 sans rien supprimer (comptes et donnees conserves). On peut le relancer sans risque.

 Ce qu'il fait :
   1. Nom affiche du realm = AndeTukki, theme de connexion = allo-dakar, « Email as username » desactive,
      Content-Security-Policy pour reCAPTCHA.
   2. Profil utilisateur : e-mail non obligatoire, attribut accountType ajoute (admin seulement), attribut roles retire.
   3. Flux « inscription andetukki » (etape « inscription progressive » en Required), puis liaison comme
      flux d'inscription du realm.

 Usage (depuis le dossier du backend, Keycloak demarre) :
   powershell -ExecutionPolicy Bypass -File keycloak\setup-registration.ps1

 Le mot de passe admin est demande au clavier ; il n'est ni affiche ni enregistre.
 Les cles reCAPTCHA se reglent a part (variables RECAPTCHA_SITE_KEY / RECAPTCHA_SECRET du conteneur Keycloak).
#>
param(
    [string]$KeycloakUrl = 'http://localhost:8081',
    [string]$Realm = 'allo-dakar',
    [string]$FlowAlias = 'inscription andetukki',
    [string]$ProviderId = 'allo-dakar-progressive-registration'
)
$ErrorActionPreference = 'Stop'

$adminUser = Read-Host 'Identifiant admin Keycloak (realm master)'
$secure = Read-Host 'Mot de passe admin Keycloak' -AsSecureString
$bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
try { $adminPass = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr) }
finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr) }

try {
    $token = Invoke-RestMethod -Method Post -Uri "$KeycloakUrl/realms/master/protocol/openid-connect/token" `
        -ContentType 'application/x-www-form-urlencoded' `
        -Body @{ grant_type = 'password'; client_id = 'admin-cli'; username = $adminUser; password = $adminPass }
}
catch { throw "Connexion admin refusee ou Keycloak injoignable ($KeycloakUrl) : $($_.Exception.Message)" }
finally { $adminPass = $null }

$headers = @{ Authorization = "Bearer $($token.access_token)" }
$base = "$KeycloakUrl/admin/realms/$Realm"

function Api([string]$Method, [string]$Path, $Body = $null) {
    $req = @{ Method = $Method; Uri = "$base$Path"; Headers = $headers; ContentType = 'application/json; charset=utf-8' }
    if ($null -ne $Body) { $req.Body = [Text.Encoding]::UTF8.GetBytes((ConvertTo-Json -InputObject $Body -Depth 30)) }
    try { $result = Invoke-RestMethod @req }
    catch { throw "Keycloak $Method $Path : $($_.Exception.Message) $($_.ErrorDetails.Message)" }
    # Sortie via une variable : PowerShell 5.1 renvoie sinon toute une liste JSON comme UN seul objet.
    $result
}

function Set-Prop($Object, [string]$Name, $Value) {
    $Object | Add-Member -NotePropertyName $Name -NotePropertyValue $Value -Force
}

# --- 1. Profil utilisateur : e-mail facultatif, attribut accountType ---
Write-Host '1/3 Profil utilisateur...'
$profile = Api GET '/users/profile'
$attrs = @($profile.attributes)
$email = $attrs | Where-Object { $_.name -eq 'email' }
if ($email -and $email.PSObject.Properties['required']) { $email.PSObject.Properties.Remove('required') }
$attrs = @($attrs | Where-Object { $_.name -ne 'roles' })
if (-not ($attrs | Where-Object { $_.name -eq 'accountType' })) {
    $attrs += [pscustomobject]@{
        name = 'accountType'; displayName = 'Type de compte'; multivalued = $false
        permissions = [pscustomobject]@{ view = @('admin'); edit = @('admin') }
    }
}
$profile.attributes = $attrs
Api PUT '/users/profile' $profile | Out-Null

# --- 2. Flux d'inscription ---
Write-Host "2/3 Flux '$FlowAlias'..."
$enc = [uri]::EscapeDataString($FlowAlias)
$flow = @(Api GET '/authentication/flows') | Where-Object { $_.alias -eq $FlowAlias }
if (-not $flow) {
    Api POST '/authentication/flows' @{
        alias = $FlowAlias; description = 'Inscription AndeTukki (progressive)'
        providerId = 'basic-flow'; topLevel = $true; builtIn = $false
    } | Out-Null
    try { Api POST "/authentication/flows/$enc/executions/execution" @{ provider = $ProviderId } | Out-Null }
    catch { throw "Etape '$ProviderId' refusee : l'extension Keycloak (keycloak-sms-otp.jar) est-elle installee ? Reconstruisez Keycloak avec docker compose up -d --build. $_" }
}
$execution = @(Api GET "/authentication/flows/$enc/executions") | Where-Object { $_.providerId -eq $ProviderId } | Select-Object -First 1
if (-not $execution) { throw "Etape '$ProviderId' absente du flux '$FlowAlias' : supprimez ce flux dans la console puis relancez le script." }
if ($execution.requirement -ne 'REQUIRED') {
    # Corps construit a part : on recopie les champs recus puis on impose REQUIRED.
    $body = @{}
    foreach ($property in $execution.PSObject.Properties) { $body[$property.Name] = $property.Value }
    $body['requirement'] = 'REQUIRED'
    Api PUT "/authentication/flows/$enc/executions" $body | Out-Null
}

# --- 3. Reglages du realm + liaison du flux ---
Write-Host '3/3 Reglages du realm...'
$realmRep = Api GET ''
Set-Prop $realmRep 'displayName' 'AndeTukki'
Set-Prop $realmRep 'displayNameHtml' ''
Set-Prop $realmRep 'loginTheme' 'allo-dakar'
Set-Prop $realmRep 'registrationEmailAsUsername' $false
Set-Prop $realmRep 'registrationFlow' $FlowAlias
$headersRep = $realmRep.browserSecurityHeaders
if (-not $headersRep) { $headersRep = [pscustomobject]@{}; Set-Prop $realmRep 'browserSecurityHeaders' $headersRep }
Set-Prop $headersRep 'contentSecurityPolicy' "frame-src 'self' https://www.google.com https://www.recaptcha.net; frame-ancestors 'self'; object-src 'none';"
Api PUT '' $realmRep | Out-Null

Write-Host ''
Write-Host "Termine. Ouvrez l'application, touchez Se connecter puis S'inscrire : vous devez voir les 4 ecrans (identite, code SMS, profil, compte)."
Write-Host "Avec SMS_PROVIDER=log, le code SMS s'affiche dans : docker compose logs -f keycloak"
