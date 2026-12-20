<#-- Inscription progressive AndeTukki (étape « allo-dakar-progressive-registration ») :
     1 identité + téléphone, 2 code SMS, 3 passager / conducteur, 4 e-mail facultatif + mot de passe. -->
<#import "template.ftl" as layout>
<@layout.registrationLayout displayMessage=true displayInfo=true; section>
    <#if section = "header">
        ${msg("regTitle")}
    <#elseif section = "form">
        <ol class="ad-steps" aria-label="${msg("regProgress")}">
            <#list ["identity", "otp", "role", "account"] as s>
                <li class="ad-step<#if s == regStep> is-current<#elseif s?index < regStepIndex> is-done</#if>"
                    <#if s == regStep>aria-current="step"</#if>>
                    <span class="ad-step__dot">${s?index + 1}</span>
                    <span class="ad-step__label">${msg("regStep_" + s)}</span>
                </li>
            </#list>
        </ol>

        <form id="kc-register-progressive" class="${properties.kcFormClass!}" action="${url.loginAction}" method="post">
            <input type="hidden" name="step" value="${regStep}"/>

            <#if regStep == "identity">
                <p class="ad-intro">${msg("regIdentityIntro")}</p>
                <div class="${properties.kcFormGroupClass!}">
                    <label for="firstName" class="${properties.kcLabelClass!}">${msg("firstName")}</label>
                    <input id="firstName" name="firstName" type="text" value="${regFirstName}" maxlength="100"
                           autocomplete="given-name" required autofocus class="${properties.kcInputClass!}"/>
                </div>
                <div class="${properties.kcFormGroupClass!}">
                    <label for="lastName" class="${properties.kcLabelClass!}">${msg("lastName")}</label>
                    <input id="lastName" name="lastName" type="text" value="${regLastName}" maxlength="100"
                           autocomplete="family-name" required class="${properties.kcInputClass!}"/>
                </div>
                <div class="${properties.kcFormGroupClass!}">
                    <label for="phone" class="${properties.kcLabelClass!}">${msg("regPhone")}</label>
                    <input id="phone" name="phone" type="tel" inputmode="tel" value="${regPhone}" maxlength="20"
                           autocomplete="tel" placeholder="77 123 45 67" required class="${properties.kcInputClass!}"
                           aria-describedby="phone-help"/>
                    <small id="phone-help" class="ad-help">${msg("regPhoneHelp")}</small>
                </div>
                <#if recaptchaSiteKey??>
                    <div class="g-recaptcha" data-sitekey="${recaptchaSiteKey}"></div>
                    <script src="${recaptchaScript}" async defer></script>
                </#if>
                <div class="${properties.kcFormGroupClass!}">
                    <input class="${properties.kcButtonClass!} ${properties.kcButtonPrimaryClass!} ${properties.kcButtonBlockClass!}"
                           type="submit" value="${msg("regSendCode")}"/>
                </div>

            <#elseif regStep == "otp">
                <p class="ad-intro">${msg("smsOtpInstruction", regPhoneMasked)}</p>
                <div class="${properties.kcFormGroupClass!}">
                    <label for="code" class="${properties.kcLabelClass!}">${msg("smsOtpCode")}</label>
                    <input id="code" name="code" type="text" inputmode="numeric" pattern="[0-9]{6}" maxlength="6"
                           autocomplete="one-time-code" required autofocus class="${properties.kcInputClass!} ad-code"/>
                </div>
                <div class="${properties.kcFormGroupClass!}">
                    <input class="${properties.kcButtonClass!} ${properties.kcButtonPrimaryClass!} ${properties.kcButtonBlockClass!}"
                           type="submit" name="validate" value="${msg("doSubmit")}"/>
                </div>
                <div class="ad-actions">
                    <button type="submit" name="resend" value="true" formnovalidate
                            class="${properties.kcButtonClass!} ${properties.kcButtonDefaultClass!}">${msg("smsOtpResend")}</button>
                    <button type="submit" name="back" value="true" formnovalidate
                            class="${properties.kcButtonClass!} ${properties.kcButtonDefaultClass!}">${msg("regChangePhone")}</button>
                </div>

            <#elseif regStep == "role">
                <p class="ad-intro">${msg("regRoleIntro")}</p>
                <fieldset class="ad-roles">
                    <legend class="ad-sr-only">${msg("regRoleIntro")}</legend>
                    <label class="ad-role">
                        <input type="radio" name="role" value="PASSENGER" required <#if regRole == "PASSENGER">checked</#if>/>
                        <span class="ad-role__title">${msg("regRolePassenger")}</span>
                        <span class="ad-role__help">${msg("regRolePassengerHelp")}</span>
                    </label>
                    <label class="ad-role">
                        <input type="radio" name="role" value="DRIVER" required <#if regRole == "DRIVER">checked</#if>/>
                        <span class="ad-role__title">${msg("regRoleDriver")}</span>
                        <span class="ad-role__help">${msg("regRoleDriverHelp")}</span>
                    </label>
                </fieldset>
                <div class="${properties.kcFormGroupClass!}">
                    <input class="${properties.kcButtonClass!} ${properties.kcButtonPrimaryClass!} ${properties.kcButtonBlockClass!}"
                           type="submit" value="${msg("regContinue")}"/>
                </div>

            <#else>
                <p class="ad-intro">${msg("regAccountIntro", regPhoneMasked)}</p>
                <div class="${properties.kcFormGroupClass!}">
                    <label for="email" class="${properties.kcLabelClass!}">${msg("regEmailOptional")}</label>
                    <input id="email" name="email" type="email" value="${regEmail}" autocomplete="email"
                           class="${properties.kcInputClass!}" aria-describedby="email-help"/>
                    <small id="email-help" class="ad-help">${msg("regEmailHelp")}</small>
                </div>
                <div class="${properties.kcFormGroupClass!}">
                    <label for="password" class="${properties.kcLabelClass!}">${msg("password")}</label>
                    <input id="password" name="password" type="password" autocomplete="new-password" required autofocus
                           class="${properties.kcInputClass!}"/>
                </div>
                <div class="${properties.kcFormGroupClass!}">
                    <label for="password-confirm" class="${properties.kcLabelClass!}">${msg("passwordConfirm")}</label>
                    <input id="password-confirm" name="password-confirm" type="password" autocomplete="new-password" required
                           class="${properties.kcInputClass!}"/>
                </div>
                <div class="${properties.kcFormGroupClass!}">
                    <input class="${properties.kcButtonClass!} ${properties.kcButtonPrimaryClass!} ${properties.kcButtonBlockClass!}"
                           type="submit" value="${msg("doRegister")}"/>
                </div>
                <div class="ad-actions">
                    <button type="submit" name="back" value="true" formnovalidate
                            class="${properties.kcButtonClass!} ${properties.kcButtonDefaultClass!}">${msg("regBack")}</button>
                </div>
            </#if>
        </form>
    <#elseif section = "info">
        <div id="kc-registration">
            <span>${msg("regAlreadyAccount")} <a href="${url.loginUrl}">${msg("doLogIn")}</a></span>
        </div>
    </#if>
</@layout.registrationLayout>
