import org.jenkinsci.plugins.structs.describable.DescribableModel
import hudson.security.ProjectMatrixAuthorizationStrategy
import hudson.security.HudsonPrivateSecurityRealm
import hudson.security.AuthorizationStrategy
import jenkins.model.Jenkins
import hudson.model.Hudson
import hudson.model.Item

def asInt(value, defaultValue=0){
    return value ? value.toInteger() : defaultValue
}
def asBoolean(value, defaultValue=false){
    return value != null ? value.toBoolean() : defaultValue
}

def setupJenkinsDatabase(config){
    def currnetRealm = jenkins.model.Jenkins.instance.securityRealm
    def securityRealm = (currnetRealm instanceof HudsonPrivateSecurityRealm) ? currnetRealm : new HudsonPrivateSecurityRealm(false)
    config.with{
        securityRealm.createAccount(adminUser, adminPassword)
        users?.each{ user ->
            securityRealm.createAccount(user.id, user.password)
        }
    }
    return securityRealm
}

def setupSaml(config){
    def realmConfig = config.realmConfig
    return realmConfig ? DescribableModel.of(org.jenkinsci.plugins.saml.SamlSecurityRealm).instantiate(realmConfig) : null
}

def setupGoogleOAuth2(config){
    def realmConfig = config.realmConfig
    return realmConfig ? DescribableModel.of(org.jenkinsci.plugins.googlelogin.GoogleOAuth2SecurityRealm).instantiate(realmConfig) : null
}


def createAuthorizationStrategy(config, adminUser){
    def strategy = new hudson.security.AuthorizationStrategy.Unsecured()
    if (!asBoolean(config['unsecureStrategy'], false)){
        strategy = new ProjectMatrixAuthorizationStrategy()
        strategy.add(Hudson.ADMINISTER, adminUser)
        config?.permissions?.each{ principal, permissions ->
            for(p in permissions){
                try{
                    def permission = hudson.security.Permission.fromId(p)
                    strategy.add(permission, principal)
                }catch(e){
                    println "Failed to set permission ${p} for principal ${principal}... ${e}"
                    e.printStackTrace()
                }
            }
        }
    }
    return strategy
}

def setupSecurityOptions(config){
    config = config ?: [:]
    // https://wiki.jenkins.io/display/JENKINS/CSRF+Protection
    config.preventCSRF = asBoolean(config.preventCSRF, true)
    config.enableScriptSecurityForDSL = asBoolean(config.enableScriptSecurityForDSL)
    config.disableRememberMe = asBoolean(config.disableRememberMe)
    config.sshdEnabled = asBoolean(config.sshdEnabled)
    config.markupFormatter = config.markupFormatter != null ? config.markupFormatter : 'plainText'

    config.with{
        if(preventCSRF){
            jenkins.model.Jenkins.instance.crumbIssuer = new hudson.security.csrf.DefaultCrumbIssuer(true)
        }else{
            jenkins.model.Jenkins.instance.setCrumbIssuer(null)
        }
        // Looked up by name: the job-dsl plugin is not part of the image
        def jobDslSecurity = jenkins.model.Jenkins.instance.getDescriptor('javaposse.jobdsl.plugin.GlobalJobDslSecurityConfiguration')
        if(jobDslSecurity){
            jobDslSecurity.useScriptSecurity = enableScriptSecurityForDSL
        }
        jenkins.model.Jenkins.instance.disableRememberMe = disableRememberMe


        if(sshdEnabled){
            org.jenkinsci.main.modules.sshd.SSHD.get().port = 16022
        }else{
            org.jenkinsci.main.modules.sshd.SSHD.get().port = -1
        }

        def mupFormatter
        if((markupFormatter instanceof Map && markupFormatter.size() == 1)){
            def key = markupFormatter.keySet()[0]
            if(key.toLowerCase() == 'RawHtmlMarkupFormatter'.toLowerCase()){
                def disableSyntaxHighlighting = asBoolean(markupFormatter[(key)]?.disableSyntaxHighlighting, false)
                mupFormatter = new hudson.markup.RawHtmlMarkupFormatter(disableSyntaxHighlighting)
            }
        }else if(markupFormatter == 'plainText'){
            mupFormatter = new hudson.markup.EscapedMarkupFormatter()
        }else if(markupFormatter == 'safeHtml'){
            mupFormatter = new hudson.markup.RawHtmlMarkupFormatter(false)
        }
        if(mupFormatter){
            jenkins.model.Jenkins.instance.markupFormatter = mupFormatter
        }

        jenkins.model.Jenkins.instance.save()
    }
}

def setupGithubOAuth2(config){
    def realmConfig = config.realmConfig
    return realmConfig ? DescribableModel.of(org.jenkinsci.plugins.GithubSecurityRealm).instantiate(realmConfig) : null
}

def setup(config){
    config = config ?: [:]
    setupSecurityOptions(config.securityOptions)

    def adminUser = config.adminUser
    def instance = Jenkins.getInstance()
    def realm
    switch(config.realm){
        case 'jenkins_database':
            realm = setupJenkinsDatabase(config)
            break
        case 'saml':
            realm = setupSaml(config)
            break
        case 'google':
            realm = setupGoogleOAuth2(config)
            break
        case 'github':
            realm = setupGithubOAuth2(config)
            break
        default:
            if(config.realm){
                println "Unsupported security realm: ${config.realm}, keeping the current one"
            }
    }
    if(realm){
        instance.setSecurityRealm(realm)
        def strategy = createAuthorizationStrategy(config, adminUser)
        if (strategy instanceof hudson.security.ProjectMatrixAuthorizationStrategy){
            instance.setAuthorizationStrategy(strategy)
        }
        instance.save()
    }
}

return this