<#import "template.ftl" as layout>
<@layout.registrationLayout displayMessage=true; section>
    <#if section = "header">
        ${msg("smsOtpTitle")}
    <#elseif section = "form">
        <form id="kc-sms-otp-form" class="${properties.kcFormClass!}" action="${url.loginAction}" method="post">
            <p>${msg("smsOtpInstruction", phoneMasked)}</p>

            <div class="${properties.kcFormGroupClass!}">
                <label for="code" class="${properties.kcLabelClass!}">${msg("smsOtpCode")}</label>
                <input id="code" name="code" type="text" inputmode="numeric" pattern="[0-9]{6}" maxlength="6"
                       autocomplete="one-time-code" autofocus class="${properties.kcInputClass!}" />
            </div>

            <div class="${properties.kcFormGroupClass!}">
                <input class="${properties.kcButtonClass!} ${properties.kcButtonPrimaryClass!} ${properties.kcButtonBlockClass!}"
                       type="submit" name="validate" value="${msg("doSubmit")}"/>
            </div>

            <div class="${properties.kcFormGroupClass!}">
                <button type="submit" name="resend" value="true" formnovalidate
                        class="${properties.kcButtonClass!} ${properties.kcButtonDefaultClass!} ${properties.kcButtonBlockClass!}">
                    ${msg("smsOtpResend")}
                </button>
            </div>
        </form>
    </#if>
</@layout.registrationLayout>
