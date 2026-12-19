import React, { ReactNode } from 'react';
import { useNavigate, Link } from 'react-router-dom';
import { useUser } from '../contexts/UserContext';
import 'flag-icons/css/flag-icons.min.css';
import StockNotifications from './StockNotifications';
import { API_BASE, API } from '../config/api';
import Swal from 'sweetalert2';
import { fetchCurrentSubscriptionStatus } from '../api/admin';
import { fetchSubscriptionPlansForOwner, submitManualSubscriptionPayment } from '../api/subscription';
import { getBoutiques, type Boutique } from '../api/dashboardClient';

// responsive layout styles (mobile overlay, transitions)
import '../styles/layout-responsive.css';

interface LayoutProps {
  children: ReactNode;
}

/** Écran moyen, ou grande tablette tactile en paysage (1280 à 1366 px). Un ordinateur garde le menu complet. */
const estTablette = () => {
  if (typeof window === 'undefined' || window.innerWidth < 768) return false;
  return window.innerWidth < 1200 || (window.innerWidth < 1400 && !!window.matchMedia?.('(pointer: coarse)').matches);
};

const Layout = ({ children }: LayoutProps) => {
  // Responsive states
  const [isMobile, setIsMobile] = React.useState<boolean>(typeof window !== 'undefined' ? window.innerWidth < 768 : false);
  const [sidebarOpen, setSidebarOpen] = React.useState<boolean>(typeof window !== 'undefined' ? window.innerWidth >= 768 : true);

  // Tablette : menu réduit à ses icônes, sauf si la personne choisit de le garder ouvert.
  const [isTablette, setIsTablette] = React.useState<boolean>(() => estTablette());
  const [menuGardeOuvert, setMenuGardeOuvert] = React.useState<boolean>(() => localStorage.getItem('menu_tablette') === 'ouvert');
  const [menuOuvertUnInstant, setMenuOuvertUnInstant] = React.useState(false);
  const menuReduit = isTablette && !menuGardeOuvert && !menuOuvertUnInstant;

  React.useLayoutEffect(() => {
    document.documentElement.classList.toggle('menu-reduit', menuReduit);
    if (menuReduit) {
      // Sous-menus refermés : le prochain appui sur une icône ouvre bien le sien.
      document.querySelectorAll('#sidebar-nav .collapse.show').forEach(sousMenu => {
        sousMenu.classList.remove('show');
        document.querySelector(`[data-bs-target="#${sousMenu.id}"]`)?.setAttribute('aria-expanded', 'false');
      });
    }
    return () => document.documentElement.classList.remove('menu-reduit');
  }, [menuReduit]);

  const basculerMenuTablette = () => {
    localStorage.setItem('menu_tablette', menuReduit ? 'ouvert' : 'reduit');
    setMenuGardeOuvert(menuReduit);
    setMenuOuvertUnInstant(false);
  };

  // Sync on resize: update isMobile and ensure sensible sidebar default
  React.useEffect(() => {
    const onResize = () => {
      try {
        const mobile = window.innerWidth < 768;
        setIsMobile(mobile);
        setIsTablette(estTablette());
        // keep sidebar open on desktop, closed on mobile by default
        setSidebarOpen(!mobile);
      } catch (e) {}
    };
    onResize();
    window.addEventListener('resize', onResize);
    return () => window.removeEventListener('resize', onResize);
  }, []);

  // Taille d'affichage de l'application (voir « Échelle » dans ubold-theme.css) ; la page de connexion n'est pas concernée.
  React.useLayoutEffect(() => {
    document.documentElement.classList.add('echelle-app');
    return () => document.documentElement.classList.remove('echelle-app');
  }, []);

  // Close sidebar (useful to pass to children)
  const closeSidebar = () => setSidebarOpen(false);
  const toggleSidebar = () => setSidebarOpen(s => !s);

  const { user, roles = [], currentBoutique } = useUser();

  const normalizeRoleName = (value?: string | null) =>
    (value || '')
      .normalize('NFD')
      .replace(/[\u0300-\u036f]/g, '')
      .replace(/^ROLE_/i, '')
      .trim()
      .toUpperCase();
  const normalizedRoles = roles.map(r => normalizeRoleName(r));
  const userType = normalizeRoleName(user?.typeUtilisateur);
  const isSuperAdmin = normalizedRoles.includes('SUPERADMIN') || userType === 'SUPERADMIN';
  const isOwner = userType === 'PROPRIETAIRE' || normalizedRoles.includes('PROPRIETAIRE');
  const isManager = userType === 'GERANT' || normalizedRoles.includes('GERANT');
  const isAdmin = userType === 'ADMIN' || userType === 'ADMINISTRATEUR' || normalizedRoles.includes('ADMIN') || normalizedRoles.includes('ADMINISTRATEUR');
  const shouldCheckSubscriptionWarning = !isSuperAdmin && (isOwner || isManager || isAdmin);
  const [subscriptionWarning, setSubscriptionWarning] = React.useState<any | null>(null);

  const openRenewSubscriptionModal = React.useCallback(async () => {
    try {
      const sub = await fetchCurrentSubscriptionStatus();
      if (!sub || !sub.configured) return;
      const currentPlanCode = (sub.planCode || 'MENSUEL').toUpperCase();
      let capturedFile: File | null = null;
      let stream: MediaStream | null = null;

      const stopCamera = () => {
        if (stream) {
          stream.getTracks().forEach((t) => t.stop());
          stream = null;
        }
      };

      const plans = await fetchSubscriptionPlansForOwner().catch(() => [] as any[]);
      const planList = Array.isArray(plans) ? plans : [];
      const defaultPlanCode = (planList.find((p: any) => String(p?.code || '').toUpperCase() === currentPlanCode)?.code || planList[0]?.code || currentPlanCode || 'MENSUEL') as string;
      const amountFor = (code: string) => {
        const p = planList.find((x: any) => String(x?.code || '').toUpperCase() === String(code || '').toUpperCase());
        const price = p?.prix != null ? Number(p.prix) : null;
        const currency = p?.devise || 'XOF';
        return price != null ? `${price} ${currency}` : 'Voir plan actif';
      };
      const planSelectOptions = planList.map((p: any) => {
        const code = String(p?.code || '');
        const label = String(p?.libelle || code || 'Plan');
        return `<option value="${code}" ${String(code).toUpperCase() === String(defaultPlanCode).toUpperCase() ? 'selected' : ''}>${label} (${code})</option>`;
      }).join('');

      const nums = {
        ORANGE_MONEY: '74745669',
        WAVE: '74745669',
        MOBICASH: '67205736',
      };

      const ask = await Swal.fire({
        title: '',
        html: `
          <div class="text-start">
            <div class="bg-primary text-white px-3 py-2 rounded-top">
              <strong>Se réabonner (manuel)</strong>
            </div>
            <div class="border border-top-0 rounded-bottom p-3">
              <label class="form-label mt-1">Formule d'abonnement</label>
              <select id="swal-sub-plan" class="swal2-input" style="margin:0 0 10px 0;width:100%">
                ${planSelectOptions || `<option value="${defaultPlanCode}" selected>${defaultPlanCode}</option>`}
              </select>
              <div class="mb-2"><strong>Montant à payer</strong>: <span id="swal-sub-amount">${amountFor(defaultPlanCode)}</span></div>
              <div class="mb-2"><strong>Numéros Mobile Money du service</strong></div>
              <div>Orange Money: ${nums.ORANGE_MONEY}</div>
              <div>Wave: ${nums.WAVE}</div>
              <div>MobiCash: ${nums.MOBICASH}</div>
              <hr />
              <label class="form-label mt-1">Canal utilisé</label>
              <select id="swal-sub-mode" class="swal2-input" style="margin:0 0 10px 0;width:100%">
                <option value="ORANGE_MONEY">Orange Money</option>
                <option value="WAVE">Wave</option>
                <option value="MOBICASH">MobiCash</option>
              </select>
              <label class="form-label">Référence transfert (optionnel)</label>
              <input id="swal-sub-ref" class="swal2-input" style="margin:0 0 10px 0;width:100%" placeholder="Ex: OM123456" />
              <label class="form-label">Photo reçu / message de transfert</label>
              <button id="swal-open-camera" type="button" class="swal2-confirm swal2-styled" style="display:inline-block;margin:0 8px 10px 0">Ouvrir caméra</button>
              <input id="swal-sub-proof" type="file" accept="image/*" capture="environment" class="swal2-file" style="display:block;width:100%;margin:0 0 10px 0" />
              <div id="swal-camera-wrap" style="display:none;border:1px solid #dbe2ea;border-radius:8px;padding:8px;margin:0 0 10px 0">
                <video id="swal-camera-video" style="width:100%;max-height:220px;background:#111;border-radius:6px" autoplay playsinline muted></video>
                <canvas id="swal-camera-canvas" style="display:none"></canvas>
                <img id="swal-camera-preview" alt="Aperçu capture" style="display:none;width:100%;max-height:220px;object-fit:contain;border-radius:6px;margin-top:8px" />
                <div style="margin-top:8px">
                  <button id="swal-camera-shot" type="button" class="swal2-confirm swal2-styled" style="display:inline-block;margin-right:8px">Capturer</button>
                </div>
              </div>
              <label class="form-label">Note (optionnel)</label>
              <input id="swal-sub-note" class="swal2-input" style="margin:0;width:100%" placeholder="Infos utiles" />
            </div>
          </div>
        `,
        showCancelButton: true,
        confirmButtonText: 'Soumettre',
        cancelButtonText: 'Annuler',
        didOpen: () => {
          const planEl = document.getElementById('swal-sub-plan') as HTMLSelectElement | null;
          const amountEl = document.getElementById('swal-sub-amount') as HTMLSpanElement | null;
          const refreshAmount = () => {
            if (amountEl) amountEl.textContent = amountFor(planEl?.value || defaultPlanCode);
          };
          planEl?.addEventListener('change', refreshAmount);
          refreshAmount();

          const openBtn = document.getElementById('swal-open-camera') as HTMLButtonElement | null;
          const shotBtn = document.getElementById('swal-camera-shot') as HTMLButtonElement | null;
          const wrap = document.getElementById('swal-camera-wrap') as HTMLDivElement | null;
          const video = document.getElementById('swal-camera-video') as HTMLVideoElement | null;
          const canvas = document.getElementById('swal-camera-canvas') as HTMLCanvasElement | null;
          const preview = document.getElementById('swal-camera-preview') as HTMLImageElement | null;

          openBtn?.addEventListener('click', async () => {
            try {
              if (!navigator.mediaDevices?.getUserMedia) {
                Swal.showValidationMessage('Caméra non supportée sur ce navigateur. Utilisez la sélection de fichier.');
                return;
              }
              stopCamera();
              stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: 'environment' } });
              if (wrap) wrap.style.display = 'block';
              if (video) {
                video.srcObject = stream;
                await video.play().catch(() => null);
              }
            } catch {
              Swal.showValidationMessage('Impossible d’ouvrir la caméra. Vérifiez les permissions puis réessayez.');
            }
          });

          shotBtn?.addEventListener('click', () => {
            if (!video || !canvas) return;
            const width = video.videoWidth || 1280;
            const height = video.videoHeight || 720;
            canvas.width = width;
            canvas.height = height;
            const ctx = canvas.getContext('2d');
            if (!ctx) return;
            ctx.drawImage(video, 0, 0, width, height);
            canvas.toBlob((blob) => {
              if (!blob) return;
              capturedFile = new File([blob], `recu-${Date.now()}.jpg`, { type: 'image/jpeg' });
              if (preview) {
                preview.src = URL.createObjectURL(capturedFile);
                preview.style.display = 'block';
              }
              stopCamera();
            }, 'image/jpeg', 0.92);
          });
        },
        willClose: () => {
          stopCamera();
        },
        preConfirm: () => {
          const selectedPlanCode = (document.getElementById('swal-sub-plan') as HTMLSelectElement | null)?.value;
          const mode = (document.getElementById('swal-sub-mode') as HTMLSelectElement | null)?.value as 'ORANGE_MONEY' | 'WAVE' | 'MOBICASH' | undefined;
          const ref = (document.getElementById('swal-sub-ref') as HTMLInputElement | null)?.value;
          const note = (document.getElementById('swal-sub-note') as HTMLInputElement | null)?.value;
          const fileFromInput = (document.getElementById('swal-sub-proof') as HTMLInputElement | null)?.files?.[0];
          const file = capturedFile || fileFromInput;
          if (!selectedPlanCode) {
            Swal.showValidationMessage('Veuillez choisir la formule');
            return null;
          }
          if (!mode) {
            Swal.showValidationMessage('Veuillez choisir le canal de paiement');
            return null;
          }
          if (!file) {
            Swal.showValidationMessage('Veuillez joindre la photo du reçu/message');
            return null;
          }
          return { selectedPlanCode, mode, ref: ref || '', note: note || '', file };
        },
      });

      if (!ask.isConfirmed || !ask.value) return;
      const res = await submitManualSubscriptionPayment(ask.value.selectedPlanCode, ask.value.mode, ask.value.file, ask.value.ref, ask.value.note);
      await Swal.fire({
        icon: 'success',
        title: 'Demande envoyée',
        text: `Référence: ${res?.reference || 'N/A'} (en attente de validation SuperAdmin)`
      });
    } catch (e: any) {
      await Swal.fire({ icon: 'error', title: 'Erreur', text: e?.message || 'Impossible de créer la demande de paiement.' });
    }
  }, []);

  React.useEffect(() => {
    let mounted = true;
    const run = async () => {
      try {
        const token = localStorage.getItem('smb_token');
        if (!token) return;
        if (!shouldCheckSubscriptionWarning) return;
        const sub = await fetchCurrentSubscriptionStatus();
        if (!mounted) return;
        if (sub?.blocked) {
          setSubscriptionWarning(sub);
        } else {
          setSubscriptionWarning(null);
        }
      } catch {
        if (mounted) setSubscriptionWarning(null);
      }
    };
    run();
    return () => { mounted = false; };
  }, [shouldCheckSubscriptionWarning, user?.id]);

  // Heartbeat to keep user presence updated
  React.useEffect(() => {
    const token = localStorage.getItem('smb_token');
    if (!token) return;

    let active = true;
    const ping = async () => {
      if (!active) return;
      try {
        await fetch(`${API}/auth/ping`, {
          method: 'POST',
          headers: { Authorization: `Bearer ${token}` }
        });
      } catch (e) {}
    };

    ping();
    const id = window.setInterval(ping, 2 * 60 * 1000);
    return () => { active = false; window.clearInterval(id); };
  }, [user?.id]);

  // Close on ESC when in mobile overlay mode
  React.useEffect(() => {
    if (!isMobile) return;
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape' && sidebarOpen) closeSidebar(); };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [isMobile, sidebarOpen]);

  React.useEffect(() => {
    const html = document.documentElement;
    const body = document.body;

    if (isMobile) {
      html.setAttribute('data-sidenav-size', 'offcanvas');
    } else {
      html.setAttribute('data-sidenav-size', 'default');
    }

    const backdropId = 'custom-backdrop';
    const removeBackdrop = () => {
      const existing = document.getElementById(backdropId);
      if (existing && existing.parentElement) existing.parentElement.removeChild(existing);
    };

    if (isMobile && sidebarOpen) {
      html.classList.add('sidebar-enable');
      if (!document.getElementById(backdropId)) {
        const backdrop = document.createElement('div');
        backdrop.id = backdropId;
        backdrop.className = 'offcanvas-backdrop fade show';
        backdrop.addEventListener('click', closeSidebar);
        document.body.appendChild(backdrop);
      }
      body.style.overflow = 'hidden';
    } else {
      html.classList.remove('sidebar-enable');
      removeBackdrop();
      body.style.overflow = '';
      body.style.paddingRight = '';
    }

    return () => {
      html.classList.remove('sidebar-enable');
      removeBackdrop();
      body.style.overflow = '';
      body.style.paddingRight = '';
    };
  }, [isMobile, sidebarOpen]);

  return (
    <div className="wrapper">
      <Sidebar
        isOpen={sidebarOpen}
        isMobile={isMobile}
        closeSidebar={closeSidebar}
        isTablette={isTablette}
        menuReduit={menuReduit}
        basculerMenu={basculerMenuTablette}
        ouvrirUnInstant={setMenuOuvertUnInstant}
      />
      <Topbar toggleSidebar={toggleSidebar} isMobile={isMobile} sidebarOpen={sidebarOpen} />
      {user && isOwner && <StockNotifications />}

      <div className="content-page">
        <div className="content">
          <div className="container-fluid">
            {subscriptionWarning && (
              <div className="alert alert-warning d-flex flex-column flex-md-row align-items-md-center justify-content-between gap-2 mt-2" role="alert">
                <div>
                  <strong>Abonnement expiré.</strong> {subscriptionWarning?.message || 'Votre abonnement a expiré. Veuillez vous réabonner pour accéder à l\'application.'}
                </div>
                <button className="btn btn-sm btn-primary" onClick={() => { void openRenewSubscriptionModal(); }}>
                  Cliquer pour se réabonner
                </button>
              </div>
            )}
            {/* Changer de boutique recharge la page affichée avec les données de la nouvelle boutique */}
            <React.Fragment key={isSuperAdmin ? currentBoutique?.id ?? 'toutes' : 'sienne'}>{children}</React.Fragment>
          </div>
        </div>
        <Footer />
      </div>
    </div>
  );
};

const Footer = () => {
  return (
    <footer className="footer">
      <div className="container-fluid">
        <div className="row px-4 py-2">
          <div className="col-md-6 text-center text-md-start">
            © Computer Service Barry CSB
          </div>
          <div className="col-md-6">
            <div className="text-md-end d-none d-md-block">
              Version 1.0
            </div>
          </div>
        </div>
      </div>
    </footer>
  );
};

const Topbar = ({ toggleSidebar, isMobile, sidebarOpen }: { toggleSidebar?: () => void, isMobile?: boolean, sidebarOpen?: boolean }) => {
  const navigate = useNavigate();
  const { user, logout, roles = [], currentBoutique, switchBoutique } = useUser();

  const isSuperAdmin = React.useMemo(
    () => (roles || []).some((r: any) => (typeof r === 'string' ? r : (r?.name || '')).toUpperCase().includes('SUPERADMIN')),
    [roles]
  );

  // A SUPERADMIN has no boutique of their own, so every boutique-scoped screen (ventes,
  // caisses, réceptions, etc.) otherwise stays empty for them. This lets them pick which
  // single boutique's data to view — same pattern already used elsewhere in the app.
  const [boutiquesList, setBoutiquesList] = React.useState<Boutique[]>([]);
  React.useEffect(() => {
    if (!isSuperAdmin) return;
    let mounted = true;
    getBoutiques()
      .then((list) => { if (mounted) setBoutiquesList(list || []); })
      .catch(() => { /* ignore - switcher just stays empty */ });
    return () => { mounted = false; };
  }, [isSuperAdmin]);

  const [notifications, setNotifications] = React.useState<any[]>([]);

  React.useEffect(() => {
    let mounted = true;
    let timer: any = null;
    const fetchNotifs = async () => {
      try {
        const notifApi = await import('../api/notification');
        const list = await notifApi.default.getUnreadNotifications();
        if (!mounted) return;
        setNotifications(list || []);
      } catch (err) {
        // ignore
      }
    };
    fetchNotifs();
    // poll every 25s for new notifications to provide near-real-time updates
    timer = setInterval(fetchNotifs, 25000);
    return () => { mounted = false; if (timer) clearInterval(timer); };
  }, [user]);

  const handleLogout = () => {
    try {
      // prefer central logout from context to clean state and navigate
      logout();
    } catch (e) {
      // fallback for safety
      localStorage.removeItem('smb_token');
      localStorage.removeItem('smb_user_data');
      navigate('/');
    }
  };

  const translateRole = (role: string) => {
    const roleMap: { [key: string]: string } = {
      'SUPERADMIN': 'Administrateur Principal',
      'ADMIN': 'Administrateur',
      'ADMINISTRATEUR': 'Administrateur',
      'MANAGER': 'Manager',
      'STOREKEEPER': 'Magasinier',
      'CASHIER': 'Caissier'
    };
    return roleMap[role.toUpperCase()] || role;
  };

  const uniqueRoles = [...new Set(roles.map(r => r.toUpperCase().trim()).filter(r => r))];
  const translatedRoles = uniqueRoles.map(r => translateRole(r));
  const displayRoles = [...new Set(translatedRoles)].join(', ');

  const initials = () => {
    const n = `${user?.prenom || ''} ${user?.nom || ''}`.trim();
    if (!n) return 'U';
    const parts = n.split(' ').filter(Boolean);
    return (parts[0]?.[0] || 'U').toUpperCase();
  };

  const displayName = `${user?.prenom || ''} ${user?.nom || ''}`.trim() || user?.pseudo || user?.email || 'Profil';
  const defaultAvatar = `/assets/images/avatar.svg`;
  const resolveAvatarUrl = (avatar?: string) => {
    if (!avatar) return defaultAvatar || `https://via.placeholder.com/64x64/0d6efd/ffffff?text=${initials()}`;
    if (avatar.startsWith('http')) return avatar;
    if (avatar.startsWith('/uploads') || avatar.startsWith('uploads')) {
      return avatar.startsWith('/') ? API_BASE + avatar : API_BASE + '/' + avatar;
    }
    // If a stale relative asset is stored (e.g. avatar.jpg), fallback to default
    if (avatar.includes('avatar.jpg') || avatar.startsWith('assets/')) {
      return defaultAvatar || `https://via.placeholder.com/64x64/0d6efd/ffffff?text=${initials()}`;
    }
    return avatar.startsWith('/') ? avatar : `/${avatar}`;
  };
  const avatarUrl = resolveAvatarUrl((user as any)?.avatar);

  const unreadCount = notifications.length;

  const [theme, setTheme] = React.useState<'light' | 'dark'>(() => {
    try {
      const stored = localStorage.getItem('__D_THEME__');
      return stored === 'dark' ? 'dark' : 'light';
    } catch (e) {
      return 'light';
    }
  });

  React.useEffect(() => {
    const html = document.documentElement;
    html.setAttribute('data-bs-theme', theme);
    html.setAttribute('data-topbar-color', theme);
    try {
      localStorage.setItem('__D_THEME__', theme);
    } catch (e) {}
  }, [theme]);

  const toggleTheme = () => setTheme(prev => (prev === 'light' ? 'dark' : 'light'));

  const openNotification = async (n: any) => {
    try {
      const notifApi = await import('../api/notification');
      await notifApi.default.markRead(n.id);
      setNotifications(prev => prev.filter(x => x.id !== n.id));
      const type = (n?.type || '').toString().trim().toUpperCase();
      if (type.startsWith('ABONNEMENT')) {
        navigate('/abonnement');
      } else {
        navigate('/depenses');
      }
    } catch (err) {
      console.warn('Failed to mark notification read', err);
    }
  };

  return (
    <header className="app-topbar">
      <div className="container-fluid topbar-menu d-flex justify-content-between align-items-center">
        <div className="d-flex align-items-center gap-2">

          <button
            className={`sidenav-toggle-button btn btn-primary btn-icon d-md-none d-flex text-white ${sidebarOpen && isMobile ? 'open' : ''}`}
            onClick={toggleSidebar}
            aria-label={sidebarOpen && isMobile ? 'Fermer le menu' : 'Ouvrir le menu'}
            aria-expanded={!!(isMobile && sidebarOpen)}
            type="button"
          >
            <i className="ti ti-menu-2 fs-22 text-white" aria-hidden />
          </button>
          {displayRoles && (
            <span className="topbar-role text-primary fw-semibold d-none d-lg-inline">
              {displayRoles}
            </span>
          )}
          {isSuperAdmin && (
            <select
              className="form-select form-select-sm d-none d-md-inline-block"
              style={{ width: 'auto', maxWidth: 220 }}
              value={currentBoutique?.id ?? ''}
              onChange={(e) => {
                const id = e.target.value ? Number(e.target.value) : null;
                const selected = id ? boutiquesList.find((b) => b.id === id) || null : null;
                switchBoutique(selected);
              }}
              title="Boutique consultée (compte administrateur)"
            >
              <option value="">Choisir une boutique...</option>
              {boutiquesList.map((b) => (
                <option key={b.id} value={b.id}>{b.nom}</option>
              ))}
            </select>
          )}
        </div>
        <div className="d-flex align-items-center gap-2">
          <button
            id="light-dark-mode"
            className="btn btn-icon btn-light"
            type="button"
            onClick={toggleTheme}
            aria-label="Changer le thème"
          >
            <i className="ti ti-sun mode-light-sun" aria-hidden></i>
            <i className="ti ti-moon mode-light-moon" aria-hidden></i>
          </button>

          <div className="dropdown me-2">
            <button className="btn btn-icon btn-light position-relative" data-bs-toggle="dropdown" aria-expanded="false">
              <i className="ti ti-bell fs-20"></i>
              {unreadCount > 0 && <span className="topbar-badge badge bg-danger">{unreadCount}</span>}
            </button>
            <ul className="dropdown-menu dropdown-menu-end p-2" style={{ minWidth: 'min(320px, 90vw)' }}>
              {notifications.length === 0 ? (
                <li className="p-2 text-muted">Aucune notification</li>
              ) : (
                notifications.map(n => (
                  <li key={n.id} className="notification-item p-2" onClick={() => openNotification(n)} style={{ cursor: 'pointer' }}>
                    <div className="d-flex align-items-center gap-2">
                      {n.boutique?.pays?.codeIso && (
                        <span className={`fi fi-${n.boutique.pays.codeIso.toLowerCase()}`} style={{ fontSize: '16px' }}></span>
                      )}
                      <div className="flex-grow-1">
                        <div className="fw-semibold">{n.type}</div>
                        <div className="text-muted small">{n.payload}</div>
                        {n.boutique && (
                          <div className="text-muted small">
                            Boutique: {n.boutique.nom}
                          </div>
                        )}
                      </div>
                    </div>
                  </li>
                ))
              )}
            </ul>
          </div>

          <div className="dropdown nav-user">
            <a
              href="#"
              className="topbar-link dropdown-toggle drop-arrow-none d-flex align-items-center gap-2 px-1"
              data-bs-toggle="dropdown"
              aria-expanded="false"
              onClick={(e) => e.preventDefault()}
            >
              <img
                src={avatarUrl}
                alt="profile"
                className="rounded-circle"
                style={{ width: '32px', height: '32px', objectFit: 'cover' }}
                onError={(e) => {
                  try {
                    console.warn('Avatar failed to load, falling back to default:', (e.currentTarget as HTMLImageElement).src);
                    (e.currentTarget as HTMLImageElement).src = defaultAvatar;
                  } catch (ex) { console.error('Failed to apply avatar fallback', ex); }
                }}
              />
              <span className="d-none d-sm-flex align-items-center gap-1">
                <span className="fw-semibold">{displayName}</span>
                <i className="ti ti-chevron-down fs-14 text-muted" aria-hidden />
              </span>
            </a>
            <ul className="dropdown-menu dropdown-menu-end">
              <li className="dropdown-header">
                <h6 className="text-overflow m-0 fw-semibold">{displayName}</h6>
                {displayRoles && <div className="text-muted small mt-1">{displayRoles}</div>}
              </li>
              <li><hr className="dropdown-divider" /></li>
              <li>
                <a className="dropdown-item" href="/profile">
                  <i className="ti ti-user-circle me-2 fs-17 align-middle" aria-hidden />
                  <span className="align-middle">Mon profil</span>
                </a>
              </li>
              <li><hr className="dropdown-divider" /></li>
              <li>
                <a
                  className="dropdown-item text-danger fw-semibold"
                  href="#"
                  onClick={(e) => { e.preventDefault(); handleLogout(); }}
                >
                  <i className="ti ti-logout me-2 fs-17 align-middle" aria-hidden />
                  <span className="align-middle">Déconnexion</span>
                </a>
              </li>
            </ul>
          </div>
        </div>
      </div>
    </header>
  );
};

interface SidebarProps {
  isOpen?: boolean;
  isMobile?: boolean;
  closeSidebar?: () => void;
  isTablette?: boolean;
  menuReduit?: boolean;
  basculerMenu?: () => void;
  ouvrirUnInstant?: (ouvert: boolean) => void;
}

const Sidebar = ({ isOpen = true, isMobile = false, closeSidebar = () => {}, isTablette = false, menuReduit = false, basculerMenu, ouvrirUnInstant }: SidebarProps) => {
  const { permissions, user, roles = [], logout } = useUser();
  const navigate = useNavigate();

  const handleSidebarLogout = () => {
    try {
      logout();
    } catch (e) {
      localStorage.removeItem('smb_token');
      localStorage.removeItem('smb_user_data');
      navigate('/');
    }
  };
  // Only use explicit permissions to show/hide UI elements. Some menus (like Configuration)
  // are also visible to owners (PROPRIETAIRE) and SUPERADMIN by role.
  const normalizedPermissions = permissions.map(p => p.toUpperCase());

  const hasAnyPermission = (codes: string[]) => {
    return codes.some(code => normalizedPermissions.includes(code.toUpperCase()));
  };

  const normalizeRoleName = (value?: string | null) =>
    (value || '')
      .normalize('NFD')
      .replace(/[\u0300-\u036f]/g, '')
      .replace(/^ROLE_/i, '')
      .trim()
      .toUpperCase();
  const normalizedRoles = roles.map(r => normalizeRoleName(r));
  const isOwner = normalizeRoleName(user?.typeUtilisateur) === 'PROPRIETAIRE' || normalizedRoles.includes('PROPRIETAIRE');
  const isSuperAdmin = normalizedRoles.includes('SUPERADMIN');

  const can = {
    dashboard: hasAnyPermission(['TABLEAU_DE_BORD_VOIR', 'TABLEAU_DE_BORD_LECTURE']),
    inventaire: hasAnyPermission(['INVENTAIRE_VOIR', 'INVENTAIRE_LECTURE']),
    fournisseurs: hasAnyPermission(['FOURNISSEUR_VOIR', 'FOURNISSEUR_LECTURE']),
    produits: hasAnyPermission(['PRODUIT_VOIR', 'PRODUIT_LECTURE']),    mouvements: hasAnyPermission(['MOUVEMENT_AUDIT', 'CAISSE_MOUVEMENT_VIEW', 'INVENTAIRE_LECTURE']),    achats: hasAnyPermission(['ACHAT_VOIR', 'COMMANDE_LECTURE']),
    venteEspece: hasAnyPermission(['VENTE_ESPECE_VOIR', 'VENTE_LECTURE']),
    venteCredit: hasAnyPermission(['VENTE_CREDIT_VOIR', 'VENTE_LECTURE']),
    caisse: hasAnyPermission(['CAISSE_VOIR', 'CAISSE_LECTURE', 'PARAMETRES_LECTURE']),
    depense: hasAnyPermission(['DEPENSE_LECTURE']),
    // utilisations/pertes: visible to users with relevant permissions or owner
    utilisations: (hasAnyPermission(['UTILISA_PERTE_CREER','UTILISA_PERTE_VOIR','UTILISA_PERTE_MODIFIER','UTILISA_PERTE_SUPPRIMER']) || isOwner),
    // documents: generated on demand
    documents: hasAnyPermission(['DOCUMENTS_VOIR']),
    rapports: hasAnyPermission(['RAPPORT_LECTURE']),
    // configuration: visible only if explicit CONFIGURATION_VOIR permission OR owner OR superadmin
    configuration: (hasAnyPermission(['CONFIGURATION_VOIR']) || isOwner || isSuperAdmin),
  }; 

  return (
    <div className="sidenav-menu" role="navigation" aria-hidden={isMobile ? (!isOpen) : false}>
      <div className="sidenav-brand">
        <span className="sidenav-brand-name">
          JÀGO DÁNAYA
        </span>
        <span className="sidenav-brand-caption">Gestion commerciale</span>
      </div>
      {isTablette && (
        <button
          type="button"
          className="menu-bascule"
          onClick={basculerMenu}
          aria-label={menuReduit ? 'Ouvrir le menu' : 'Réduire le menu'}
          aria-expanded={!menuReduit}
        >
          <i className={`ti ${menuReduit ? 'ti-chevron-right' : 'ti-chevron-left'}`}></i>
        </button>
      )}
      <div className="scrollbar" data-simplebar>
        <ul
          className="side-nav"
          id="sidebar-nav"
          onClick={(e) => {
            try {
              const a = (e.target as HTMLElement).closest('a.side-nav-link');
              if (a && isMobile && !a.hasAttribute('data-bs-toggle')) {
                // close when navigating on mobile (but not when toggling submenu)
                closeSidebar();
              }
              // Tablette : une icône à sous-menu ouvre le menu, choisir une page le réduit de nouveau.
              if (a && isTablette) ouvrirUnInstant?.(a.hasAttribute('data-bs-toggle'));
            } catch (ex) {}
          }}
        >

          {can.dashboard && (
          <li className="side-nav-item">
            <Link to="/dashboard" className="side-nav-link">
              <span className="menu-icon"><i className="ti ti-dashboard"></i></span>
              <span className="menu-text">Tableau de bord</span>
            </Link>
          </li>
          )}

          {can.inventaire && (
          <li className="side-nav-item">
            <a className="side-nav-link" data-bs-target="#inventaire-nav" data-bs-toggle="collapse" href="#">
              <span className="menu-icon"><i className="ti ti-clipboard-list"></i></span>
              <span className="menu-text">Inventaire</span>
              <i className="ti ti-chevron-down ms-auto"></i>
            </a>
            <ul id="inventaire-nav" className="collapse" data-bs-parent="#sidebar-nav">
              <li>
                <Link to="/inventaires" className="side-nav-link" style={{ paddingLeft: '40px' }}>
                  <span>Liste des Inventaires</span>
                </Link>
              </li>
              <li>
                <Link to="/inventaires/new" className="side-nav-link" style={{ paddingLeft: '40px' }}>
                  <span>Nouveau Inventaire</span>
                </Link>
              </li>
            </ul>
          </li>
          )}
          {can.fournisseurs && (
          <li className="side-nav-item">
            <a className="side-nav-link" data-bs-target="#fournisseur-nav" data-bs-toggle="collapse" href="#">
              <span className="menu-icon"><i className="ti ti-truck"></i></span>
              <span className="menu-text">Fournisseur</span>
              <i className="ti ti-chevron-down ms-auto"></i>
            </a>
            <ul id="fournisseur-nav" className="collapse" data-bs-parent="#sidebar-nav">
              <li>
                <Link to="/fournisseurs" className="side-nav-link" style={{ paddingLeft: '40px' }}>
                  <span>Liste des fournisseurs</span>
                </Link>
              </li>
            </ul>
          </li>
          )}
          {can.produits && (
          <li className="side-nav-item">
            <a className="side-nav-link" data-bs-target="#produits-nav" data-bs-toggle="collapse" href="#">
              <span className="menu-icon"><i className="ti ti-package"></i></span>
              <span className="menu-text">Produits</span>
              <i className="ti ti-chevron-down ms-auto"></i>
            </a>
            <ul id="produits-nav" className="collapse" data-bs-parent="#sidebar-nav">
              <li>
                <Link to="/produits" className="side-nav-link" style={{ paddingLeft: '40px' }}>
                  <span>Liste produits</span>
                </Link>
              </li>
              { (normalizedPermissions.includes('TRANSFERT_VOIR') || normalizedPermissions.includes('INVENTAIRE_LECTURE')) && (
              <li>
                <Link to="/produits/transfert" className="side-nav-link" style={{ paddingLeft: '40px' }}>
                  <span>Transfert</span>
                </Link>
              </li>
              ) }
              {can.mouvements && (
              <li>
                <Link to="/mouvements" className="side-nav-link" style={{ paddingLeft: '40px' }}>
                  <span>Mouvement</span>
                </Link>
              </li>
              )}
              { can.utilisations && (
              <li>
                <Link to="/utilisations" className="side-nav-link" style={{ paddingLeft: '40px' }}>
                  <span>Utilisations/pertes</span>
                </Link>
              </li>
              ) }
            </ul>
          </li>
          )}
          {can.achats && (
          <li className="side-nav-item">
            <a className="side-nav-link" data-bs-target="#achats-nav" data-bs-toggle="collapse" href="#">
              <span className="menu-icon"><i className="ti ti-shopping-cart"></i></span>
              <span className="menu-text">Achats</span>
              <i className="ti ti-chevron-down ms-auto"></i>
            </a>
            <ul id="achats-nav" className="collapse" data-bs-parent="#sidebar-nav">
              <li>
                <Link to="/commande-fournisseur" className="side-nav-link" style={{ paddingLeft: '40px' }}>
                  <span>Commande</span>
                </Link>
              </li>
              <li>
                <Link to="/liste-commandes" className="side-nav-link" style={{ paddingLeft: '40px', whiteSpace: 'normal', wordBreak: 'break-word' }}>
                  <span>Liste commandes fournisseurs</span>
                </Link>
              </li>
              <li>
                <Link to="/historique" title="Historique (Réceptions & Paiements)" className="side-nav-link" style={{ paddingLeft: '40px', whiteSpace: 'normal', wordBreak: 'break-word' }}>
                  <span>Historique</span>
                </Link>
              </li>
            </ul>
          </li>
          )}

          {(can.documents || can.rapports) && (
          <li className="side-nav-item">
            <a className="side-nav-link" data-bs-target="#documents-nav" data-bs-toggle="collapse" href="#">
              <span className="menu-icon"><i className="ti ti-file-text"></i></span>
              <span className="menu-text">Documents/Rapports</span>
              <i className="ti ti-chevron-down ms-auto"></i>
            </a>
            <ul id="documents-nav" className="collapse" data-bs-parent="#sidebar-nav">
              {can.documents && (
              <li>
                <Link to="/documents" className="side-nav-link" style={{ paddingLeft: '40px' }}>
                  <span>Documents</span>
                </Link>
              </li>
              )}
              {can.rapports && (
              <li>
                <Link to="/rapports" className="side-nav-link" style={{ paddingLeft: '40px' }}>
                  <span>Rapports</span>
                </Link>
              </li>
              )}
            </ul>
          </li>
          )}
          {can.venteEspece && (
          <li className="side-nav-item">
            <Link to="/ventes/espece" className="side-nav-link">
              <span className="menu-icon"><i className="ti ti-cash"></i></span>
              <span className="menu-text">Vente en Espèce</span>
            </Link>
          </li>
          )}
          {can.venteCredit && (
          <li className="side-nav-item">
            <a className="side-nav-link" data-bs-target="#ventes-nav" data-bs-toggle="collapse" href="#">
              <span className="menu-icon"><i className="ti ti-credit-card"></i></span>
              <span className="menu-text">Ventes</span>
              <i className="ti ti-chevron-down ms-auto"></i>
            </a>
            <ul id="ventes-nav" className="collapse" data-bs-parent="#sidebar-nav">
              <li>
                <Link to="/ventes" className="side-nav-link" style={{ paddingLeft: '5px' }}>
                  <span>Ajouter Vente</span>
                </Link>
              </li>
              <li>
                <Link to="/liste-commandes?mode=vente" className="side-nav-link" style={{ paddingLeft: '5px', whiteSpace: 'normal', wordBreak: 'break-word' }}>
                  <span>Liste commandes clients</span>
                </Link>
              </li>
              <li>
                <Link to="/ventes/historique" className="side-nav-link" style={{ paddingLeft: '5px' }}>
                  <span>Historique Ventes</span>
                </Link>
              </li>
            
            </ul>
          </li>
          )}
          {can.caisse && (
          <li className="side-nav-item">
            <a className="side-nav-link" data-bs-target="#caisse-nav" data-bs-toggle="collapse" href="#">
              <span className="menu-icon"><i className="ti ti-wallet"></i></span>
              <span className="menu-text">Caisse</span>
              <i className="ti ti-chevron-down ms-auto"></i>
            </a>
            <ul id="caisse-nav" className="collapse" data-bs-parent="#sidebar-nav">
              <li>
                <Link to="/caisses" className="side-nav-link" style={{ paddingLeft: '40px' }}>
                  <span>Régistre de caisse</span>
                </Link>
              </li>
              {can.depense && (
              <li>
                <Link to="/depenses" className="side-nav-link" style={{ paddingLeft: '40px' }}>
                  <span>Dépenses</span>
                </Link>
              </li>
              )}
            </ul>
          </li>
          )}
          {can.configuration && (
          <li className="side-nav-item">
            <a href="/configuration" className="side-nav-link">
              <span className="menu-icon"><i className="ti ti-settings"></i></span>
              <span className="menu-text">Configuration</span>
            </a>
          </li>
          )}
        
          <li className="side-nav-item">
            <Link to="/documentation" className="side-nav-link">
              <span className="menu-icon"><i className="ti ti-book"></i></span>
              <span className="menu-text">Documentation</span>
            </Link>
          </li>
        </ul>
      </div>
      <div className="sidenav-footer" style={{ borderTop: '1px solid var(--jako-border, rgba(255,255,255,0.08))', padding: '10px 16px' }}>
        <a
          href="#"
          className="side-nav-link text-danger fw-semibold"
          onClick={(e) => { e.preventDefault(); handleSidebarLogout(); }}
        >
          <span className="menu-icon"><i className="ti ti-logout"></i></span>
          <span className="menu-text">Déconnexion</span>
        </a>
      </div>
    </div>
  );
};

export default Layout;
