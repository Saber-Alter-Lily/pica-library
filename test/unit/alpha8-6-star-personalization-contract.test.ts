import fs from 'node:fs'
import { describe, expect, it } from 'vitest'

describe('Alpha8.6 Star personalization contracts after source/settings convergence', () => {
    it('keeps the four-destination mobile shell while Online owns account actions', () => {
        const home = fs.readFileSync('mobile/android-alpha2/app/src/main/java/com/picalibrary/android/HomeActivity.java','utf8')
        const shell = fs.readFileSync('mobile/android-alpha2/app/src/main/java/com/picalibrary/android/ShellPolicy.java','utf8')
        const online = fs.readFileSync('mobile/android-alpha2/app/src/main/java/com/picalibrary/android/PicaBrowseActivity.java','utf8')
        const ui = fs.readFileSync('mobile/android-alpha2/app/src/main/java/com/picalibrary/android/Ui.java','utf8')
        expect(shell).toContain('{"书库","推荐","在线","设置"}')
        expect(home).toContain('PicaBrowseActivity.class')
        expect(home).toContain('SettingsActivity.class')
        // The compact library header exposes manual refresh through its accessible More action.
        const options = home.slice(home.indexOf('private void libraryOptions()'), home.indexOf('private void library()'))
        expect(home).toContain('Button more=compact("⋯",v->libraryOptions())')
        expect(home).toContain('more.setContentDescription(LocalizedText.ui(this,"书库更多操作"')
        expect(home).toContain('libraryHeader(p,history,shelfButton,more)')
        expect(options).toMatch(/View sync=SettingsRow\.row\(this,LocalizedText\.ui\(this,"刷新书库"[^\n]+v->\{\s*dialog\.dismiss\(\);if\(!libraryRefreshing\)refreshLibrary\(true\);/)
        expect(options).toContain('sync.setEnabled(!libraryRefreshing)')
        expect(options).toContain('options.addView(sync);dialog.setView(options);dialog.show()')
        expect(online).toContain('R.drawable.ic_person_24')
        expect(online).toContain('AccountSourcesActivity.class')
        expect(ui).toContain('static ImageButton iconButton')
    })

    it('keeps GitHub Star as the theme gate but now requires authenticated account proof', () => {
        const service = fs.readFileSync('src/services/personalization-service.ts','utf8')
        const store = fs.readFileSync('mobile/android-alpha2/app/src/main/java/com/picalibrary/android/ThemePackStore.java','utf8')
        const sync = fs.readFileSync('mobile/android-alpha2/app/src/main/java/com/picalibrary/android/ThemePackSync.java','utf8')
        const appearance = fs.readFileSync('mobile/android-alpha2/app/src/main/java/com/picalibrary/android/AppearanceActivity.java','utf8')
        const activity = fs.readFileSync('mobile/android-alpha2/app/src/main/java/com/picalibrary/android/ThemePackActivity.java','utf8')
        expect(service).toContain('installAuthenticatedStarProof')
        expect(service).toContain('github-star-proof-v2.json')
        expect(service).toContain('github-account-device-flow')
        expect(store).toContain('StarAccessStore.enabled(c)')
        expect(sync).toContain('/mobile/v1/star-access')
        expect(appearance).toContain('StarAccessStore.enabled(this)')
        expect(appearance).toContain('"GitHub Star"')
        expect(activity).toContain('StarAccessStore.enabled(this)')
        expect(activity).toContain('GitHubAccountAuth.start')
        expect(activity).toContain('从电脑同步已验证账号')
        expect(appearance).not.toContain('SupporterEntitlement.themePacksEnabled')
        expect(activity).not.toContain('SupporterEntitlement.themePacksEnabled')
    })

    it('prevents the double file-picker trigger and header mascot collision', () => {
        const studio = fs.readFileSync('web/alpha8-theme-help.js', 'utf8')
        const product = fs.readFileSync('web/alpha8-product.js', 'utf8')
        expect(studio).not.toContain('refDrop.onclick = () => refInput.click()')
        expect(studio).not.toContain('themeDrop.onclick = () => themeInput.click()')
        expect(product).not.toContain('drop.onclick = () => input.click()')
        expect(studio).not.toContain("$('.app-header').appendChild(image)")
    })

    it('ships the fixed brand icon and full Pica Violet Star theme', () => {
        expect(fs.existsSync('web/pica-library-icon.webp')).toBe(true)
        expect(fs.existsSync('web/pica-violet-default.pica-theme')).toBe(true)
        expect(fs.existsSync('mobile/android-alpha2/app/src/main/res/drawable-nodpi/pica_launcher.webp')).toBe(true)
        expect(fs.existsSync('mobile/android-alpha2/app/src/main/assets/pica-violet-default.pica-theme')).toBe(true)
    })
})
